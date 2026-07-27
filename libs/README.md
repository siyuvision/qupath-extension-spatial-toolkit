# 内置依赖

## qupath-extension-instanseg-0.1.6.jar

InstanSeg 的推理内核，用来在不装 Python 的情况下做细胞分割。

**不放在 Maven 上**，QuPath 的扩展通过 GitHub 发布分发，所以这里直接内置一份，构建才可重现。原始来源是 QuPath 自带的扩展目录：

```
QuPath/v0.7/extensions/catalogs/QuPath catalog/QuPath InstanSeg extension/v0.1.6/main-jar/
```

**许可证：Apache License 2.0**，允许再分发。构建时只取 `qupath.ext.instanseg.core` 包并重定位到
`qupath.ext.spatialtoolkit.shaded.instanseg`，它自己的 UI 和扩展注册文件被排除，
许可证文本随 jar 一起保留。

升级时换掉这个文件并同步改 `build.gradle.kts` 里的版本号。
