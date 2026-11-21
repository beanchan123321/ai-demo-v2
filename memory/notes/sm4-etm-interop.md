---
topic: SM4 完整性方案（CBC+HMAC-SM3 EtM）
conclusion: sm-crypto 不支持 GCM → 选 CBC+HMAC-SM3 Encrypt-then-MAC；MAC 输入必须是 hex 串的 ASCII 字节（勿先 hex 解码）；前后端开关必须同步升降级
source: sm4-etm-interop.md
last_verified: 2026-10-27
class: pattern
---

## 现状

v1 传输链路完整性方案（2026-10-23 上线，10-27 离线解密片段实测可用）。算法选型与坑位对 v2 同样成立。

## 根因

前端唯一依赖 sm-crypto 0.4.0 只支持 ECB/CBC，但内建标准 HMAC（sm3(data,{mode:'hmac',key})，key 传 hex 字符串）与 BouncyCastle HMac(new SM3Digest()) bit 级互通（双端实算验证+固定向量单测）→ GCM 不可行，EtM 组合可行。

## 结论

- 报文格式：hex(IV,32字符)+hex(密文)+hex(HMAC-SM3,64字符)。**MAC 计算的是 hex 串本身的 ASCII/UTF-8 字节**（后端 data.getBytes(UTF_8)；前端直接 sm3(hexStr,{mode:'hmac',...}) 让 sm-crypto 做 utf8ToArray）——若先 hexToBytes 再哈希，字节流不同 MAC 永不匹配（实测踩过）。
- MAC 密钥派生：SM3(SM4_KEY + "aidemo-sm4-mac")（盐改动须双端同改）；比较用 MessageDigest.isEqual 常量时间。
- 开关：服务端 Nacos aidemo.security.require-sm4-mac（默认 true，需重启网关）↔ 前端构建期 VITE_SM4_HMAC；**前后端必须同时升降级**，单侧带 MAC 另一侧不带即解密失败；回退=双侧同步置 false + 前端重建。
- Sm4Util 保留 2 参重载（requireMac=false）专供服务端内部存储加密（如 TOTP 密钥），存量老格式不受开关影响；网关互通链路必须 3 参。
- 跨语言固定向量（key=0123456789abcdeffedcba9876543210，公开测试向量）：Java 侧在 common 的 Sm4UtilMacTest（含 Node 生成完整报文→Java 解密 e2e 向量），JS 侧向量注释在 ai-admin/src/utils/sm4.js。
- 离线解密网关响应（Node 实测）：sm4.decrypt(cipherHex,key,{iv,mode:'cbc',padding:'pkcs#7',output:'array'})；切分=base64 解码后 iv=raw.slice(0,32)、mac=raw.slice(-64)、cipher=raw.slice(32,-64)；**必须 output:'array' 再 Buffer.from 转 utf8**——默认 hex 输出对中文内容得空结果。

## 复用条件

- v2 若沿用 sm-crypto 生态做前后端加密：直接套 EtM 报文格式+双端固定向量单测起步；密钥一律环境注入，密钥值不入库不入仓不入 memory。
