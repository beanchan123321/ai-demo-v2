// by [GLM] CHB - Sonar S1118：纯静态工具类补私有构造器
package com.aidemo.api.warehouse.seatunnel;
import com.aidemo.api.warehouse.entity.DwSyncTask;
/**
 * SeaTunnel CDC 同步 Job HOCON 配置构建器
 * 生成 MySQL CDC → Doris Sink 的 Job 配置
 */
public class CdcSyncJobBuilder {
    private CdcSyncJobBuilder() {
    }
    /**
     * 根据同步任务构建 SeaTunnel HOCON 配置
     */
    public static String buildConfig(DwSyncTask task) {
        return """
                env {
                    parallelism = 1
                    job.mode = "STREAMING"
                    checkpoint.interval = 10000
                }
                
                source = MySQL-CDC {
                    hostname = "${source.hostname}"
                    port = ${source.port:3306}
                    database-names = ["${source.database}"]
                    table-names = ["${source.database}.%s"]
                    username = "${source.username}"
                    password = "${source.password}"
                    base-url = "jdbc:mysql://${source.hostname}:${source.port:3306}/${source.database}?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true"
                    startup.mode = "initial"
                }
                
                sink = Doris {
                    doris.config {
                        "format" = "json"
                        "read_json_by_line" = "true"
                    }
                    doris.fe.http.address = "${doris.fe.host}:${doris.fe.port:8030}"
                    doris.jdbc.url = "jdbc:mysql://${doris.fe.host}:${doris.fe.query.port:9030}/${doris.database}"
                    doris.username = "${doris.username}"
                    doris.password = "${doris.password}"
                    table_list = [
                        {
                            table-database = "${doris.database}"
                            table-identifier = "${doris.database}.%s"
                        }
                    ]
                }
                """.formatted(task.getSourceTable(), task.getTargetTable());
    }
}
