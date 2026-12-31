# Termux:Dsh 2.2.33

> 历史二进制归档。仓库当前的源码树是 2.2.53；这个 tag 只归档 2.2.33 的 APK，不包含 2.2.33 的源码。

- 大小：157,217 字节
- SHA-256：`bb98364fb9eefb16c7503f22b2ced06fb81b64654cc685a82f17aaea59bb3e42`
- 日志：文件打开改用只读 token 化 ContentProvider（`com.termux.dsh.openfiles`），
  避免 SAF 临时授权失效导致的 `SecurityException`；不复制、不导出文件。

APK 文件：`TermuxDsh-2.2.33.apk`

