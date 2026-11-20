//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135/S1141：loop() 拆分 collectMore/flushBatch，中断退出改置 running=false（语义不变）
package com.aidemo.api.admin.consumer;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.api.admin.mapper.SysMessageMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 系统消息批量写入器（消费端微批）。
 *
 * <p>背景：rocketmq-spring 2.3.x 的 {@code RocketMQListener} 只会逐条回调，
 * 每条消息一次判重查询 + 一次 INSERT，单条吞吐只有个位数 TPS。本类在应用侧做微批：
 * 消费线程把待写行投递到有界队列，后台线程每 20ms 或攒到 64 条执行一次
 * {@code INSERT IGNORE}（配合 sys_message 的 (dedup_key,user_id) 唯一索引保证幂等）。</p>
 *
 * <p>语义：</p>
 * <ul>
 *   <li>低峰只有 1 条时也会在 20ms 内落库，不会等待凑满一批；</li>
 *   <li>消费线程等待本批落库结果后再返回，返回即 ack，进程崩溃不会丢已 ack 的消息；</li>
 *   <li>写入失败/等待超时抛出异常，交由 MQ 重试；唯一索引保证重试不会重复；</li>
 *   <li>队列有界（4096 批），满时消费线程阻塞形成背压，避免无界堆积。</li>
 * </ul>
 *
 * @author ZR
 * @date 2026-11-16
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysMessageBatchWriter {

    /** 单批最大行数 */
    private static final int MAX_BATCH_SIZE = 64;

    /** 后台线程最长等待时间（毫秒）：决定低峰单条消息的最大落库延迟 */
    private static final long FLUSH_INTERVAL_MS = 20L;

    /** 队列容量（批次数）：满时消费线程阻塞，形成背压 */
    private static final int QUEUE_CAPACITY = 4096;

    /** 消费线程等待本批落库的超时（毫秒），超时抛异常触发 MQ 重试（P0-5：5s→10s） */
    private static final long WAIT_TIMEOUT_MS = 10_000L;

    /** flusher 线程数（P0-5：单线程分片为 4 个，提高批量写入并发） */
    private static final int FLUSHER_THREADS = 4;

    private final SysMessageMapper sysMessageMapper;

    private final ObjectProvider<MeterRegistry> meterRegistryProvider;

    private final BlockingQueue<BatchItem> queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);

    private final AtomicLong totalRows = new AtomicLong();

    private final AtomicLong flushCount = new AtomicLong();

    private final AtomicLong timeoutCount = new AtomicLong();

    private final AtomicLong lastFlushMillis = new AtomicLong();

    private final AtomicLong lastBatchSize = new AtomicLong();

    private volatile boolean running = true;

    private final List<Thread> flushers = new ArrayList<>(FLUSHER_THREADS);

    /** 消费线程调用：投递并等待本批落库结果 */
    public void submit(List<SysMessage> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        CompletableFuture<Void> done = new CompletableFuture<>();
        try {
            if (!queue.offer(new BatchItem(rows, done), WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("系统消息写队列已满，等待超时");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("系统消息写队列等待被中断", e);
        }
        try {
            done.get(WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            timeoutCount.incrementAndGet();
            throw new IllegalStateException("系统消息批量落库超时", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException("系统消息批量落库失败", cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("系统消息批量落库等待被中断", e);
        }
    }

    @PostConstruct
    public void start() {
        for (int i = 0; i < FLUSHER_THREADS; i++) {
            Thread thread = new Thread(this::loop, "sys-message-batch-writer-" + i);
            thread.setDaemon(true);
            thread.start();
            flushers.add(thread);
        }
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry != null) {
            Gauge.builder("sys.message.writer.queue", queue, q -> q.size())
                    .description("待写批次队列深度").register(registry);
            Gauge.builder("sys.message.writer.batch.size", lastBatchSize, AtomicLong::get)
                    .description("最近一批行数").register(registry);
            Gauge.builder("sys.message.writer.flush.millis", lastFlushMillis, AtomicLong::get)
                    .description("最近一批落库耗时(ms)").register(registry);
            Gauge.builder("sys.message.writer.flushes", flushCount, AtomicLong::get)
                    .description("累计批次").register(registry);
            Gauge.builder("sys.message.writer.timeouts", timeoutCount, AtomicLong::get)
                    .description("落库等待超时次数").register(registry);
            Gauge.builder("sys.message.writer.rows", totalRows, AtomicLong::get)
                    .description("累计写入行数").register(registry);
        }
        log.info("[SysMessageBatchWriter] 启动，批上限={}，flush间隔={}ms，flusher={}",
                MAX_BATCH_SIZE, FLUSH_INTERVAL_MS, FLUSHER_THREADS);
    }

    @PreDestroy
    public void stop() {
        running = false;
        for (Thread thread : flushers) {
            thread.interrupt();
        }
        for (Thread thread : flushers) {
            try {
                thread.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        flushOnce();
        log.info("[SysMessageBatchWriter] 停止，累计写入 {} 行，批次={}，超时={}",
                totalRows.get(), flushCount.get(), timeoutCount.get());
    }

    private void loop() {
        while (running) {
            try {
                BatchItem first = queue.poll(FLUSH_INTERVAL_MS, TimeUnit.MILLISECONDS);
                if (first != null) {
                    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776/S135/S1141：凑批与落库提取为私有方法；
                    // 中断改为置 running=false 退出（原 break 语义等价，循环体后无代码）
                    List<SysMessage> batch = new ArrayList<>(MAX_BATCH_SIZE);
                    List<CompletableFuture<Void>> futures = new ArrayList<>();
                    collect(first, batch, futures);
                    collectMore(batch, futures);
                    flushBatch(batch, futures);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                running = false;
            } catch (Exception e) {
                // 后台线程不能退出，否则队列永久阻塞
                log.error("[SysMessageBatchWriter] 写入循环异常", e);
            }
        }
    }

    /** 继续凑批至 MAX_BATCH_SIZE（队列取空即止） */
    private void collectMore(List<SysMessage> batch, List<CompletableFuture<Void>> futures) {
        while (batch.size() < MAX_BATCH_SIZE) {
            BatchItem next = queue.poll();
            if (next == null) {
                return;
            }
            collect(next, batch, futures);
        }
    }

    /** 单批落库：成功完成 future，失败以异常完成（交由 MQ 重试） */
    private void flushBatch(List<SysMessage> batch, List<CompletableFuture<Void>> futures) {
        try {
            long flushStart = System.currentTimeMillis();
            sysMessageMapper.insertBatchIgnore(batch);
            lastFlushMillis.set(System.currentTimeMillis() - flushStart);
            lastBatchSize.set(batch.size());
            flushCount.incrementAndGet();
            futures.forEach(f -> f.complete(null));
            long total = totalRows.addAndGet(batch.size());
            if (total % 1000 < batch.size()) {
                log.info("[SysMessageBatchWriter] 累计写入 {} 行（最近一批 {} 行，{}ms）",
                        total, batch.size(), lastFlushMillis.get());
            }
        } catch (Exception e) {
            log.error("[SysMessageBatchWriter] 批量写入失败，batch={}，交由 MQ 重试", batch.size(), e);
            futures.forEach(f -> f.completeExceptionally(e));
        }
    }

    private void collect(BatchItem item, List<SysMessage> batch, List<CompletableFuture<Void>> futures) {
        batch.addAll(item.rows());
        futures.add(item.done());
    }

    /** 停机前把队列剩余批次同步写完（尽力而为） */
    private void flushOnce() {
        List<BatchItem> items = new ArrayList<>();
        queue.drainTo(items);
        if (items.isEmpty()) {
            return;
        }
        List<SysMessage> batch = new ArrayList<>(MAX_BATCH_SIZE);
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (BatchItem item : items) {
            collect(item, batch, futures);
        }
        try {
            sysMessageMapper.insertBatchIgnore(batch);
            futures.forEach(f -> f.complete(null));
            totalRows.addAndGet(batch.size());
        } catch (Exception e) {
            futures.forEach(f -> f.completeExceptionally(e));
            log.error("[SysMessageBatchWriter] 停机写入剩余 {} 行失败", batch.size(), e);
        }
    }

    /** 待写批次：行 + 等待结果 */
    private record BatchItem(List<SysMessage> rows, CompletableFuture<Void> done) {
    }
}
