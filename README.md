# JasyptView

一个面向 Spring Boot 项目的 IntelliJ IDEA 插件：为每个项目单独配置 Jasypt 密钥，在不修改源文件的前提下展示 `ENC(...)` 的明文，并支持在密钥更换后批量重新加密。

## 功能

- **编辑器内联解密**：在 `.yml`、`.yaml`、`.properties` 中，`ENC(...)` 右侧直接显示解密结果；点击提示可复制明文，提示中同时展示配置项路径、密钥来源、算法和错误原因。
- **界面语言**：默认跟随 IDEA 界面语言，也可在设置页固定为简体中文或 English。
- **集中查看**：`JasyptView` 工具窗口按文件分组列出项目内全部加密项，支持搜索文件/配置项/密文/明文、显示或隐藏明文、复制明文/密文/`ENC(...)` 原文、双击跳回源码位置。
- **按项目配置密钥**：支持 IDE 密码保险箱、项目配置文件、密钥文件、环境变量、JVM 系统属性，以及自动检测。
- **兼容 Jasypt 参数**：算法、密钥迭代次数、Salt/IV 生成器、输出格式、自定义前后缀均可从项目配置自动读取，也可在设置页手动指定。
- **批量重新加密**：输入新密钥后预览所有新密文，勾选要更新的配置，按文件原地写回；写入通过 `WriteCommandAction` 完成，可撤销。
- **性能**：解密结果 LRU 缓存、配置解析缓存 30 秒、文件扫描按 `modificationStamp` 缓存、项目扫描在后台单线程执行并做 150 ms 去抖；单文件扫描上限 2 MB。

## 安装

1. 执行 `.\gradlew.bat buildPlugin "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA"`。
2. 在 IDEA 中打开 **Settings → Plugins → ⚙ → Install Plugin from Disk...**。
3. 选择 `build/distributions/JasyptView-0.1.5.zip`，重启 IDE。

要求 IntelliJ IDEA 2026.3（build 263）及以上；插件以 Java 25 字节码发布。

## 配置密钥

打开 **Settings → Tools → JasyptView**。

设置页最上方的“语言”默认跟随 IDEA 界面语言，也可以固定为简体中文或 English；完整生效需要重启 IDE。

### 密钥来源

| 来源 | 说明 |
| --- | --- |
| 自动检测（默认，推荐） | 依次尝试：IDE 密码保险箱 → 项目配置 → 密钥文件（已指定路径时）→ 环境变量 → 系统属性 |
| IDE 密码保险箱 | 密码只保存在 IDE 的 Password Safe 中，不写入项目文件 |
| 项目配置 | 从项目内的 `jasypt.properties`、`jasypt.yml/yaml`、`application*.yml/yaml/properties`、`bootstrap*`、`.env*` 中读取 `jasypt.encryptor.password`，也支持 `jasypt.encryptor.password-file` 指向的密钥文件 |
| 密钥文件 | 读取指定文件。支持 `jasypt.encryptor.password=...`、`password=...`、YAML 键值，或文件第一行纯文本密钥；同时可读取文件内的 `jasypt.encryptor.*` 参数 |
| 环境变量 | 默认变量名 `JASYPT_ENCRYPTOR_PASSWORD`，可自定义；未配置自定义名时会回退到该默认变量 |
| 系统属性 | 默认属性名 `jasypt.encryptor.password`，可自定义 |

密钥来源中的值支持 Spring 风格占位符：`${VAR}`、`${VAR:default}`、`${env:VAR}`、`${sys:property}`。

“项目配置文件”和“密钥文件”的区别：

- **项目配置文件**会主动在项目内容根中查找 `jasypt.properties`、`application*.yml/properties`、`bootstrap*`、`.env*`，也可以跟随其中的 `jasypt.encryptor.password-file`。
- **密钥文件**只读取你在设置页指定的那一个文件，不扫描项目；路径可以指向项目外，适合密钥统一放在本机某个位置。
- **环境变量**和**系统属性**读取的是 IDEA 进程本身的值，不是 Spring Boot 应用启动时的值，修改后需要重启 IDE。

> 自动检测时，密码保险箱优先级最高。如果项目里的密钥已更换，请先在设置页点击“清除已保存密码”，否则会继续使用旧密钥。

### 加密参数

自动读取以下配置（存在时覆盖设置页默认值）：

```properties
jasypt.encryptor.algorithm=PBEWITHHMACSHA512ANDAES_256
jasypt.encryptor.key-obtention-iterations=1000
jasypt.encryptor.salt-generator-classname=org.jasypt.salt.RandomSaltGenerator
jasypt.encryptor.iv-generator-classname=org.jasypt.iv.RandomIvGenerator
jasypt.encryptor.string-output-type=base64
jasypt.encryptor.property.prefix=ENC(
jasypt.encryptor.property.suffix=)
```

默认值与 Spring Boot 集成 Jasypt 时的常见配置一致。若项目使用旧算法（如 `PBEWithMD5AndDES`），开启“失败时尝试常见算法”可自动回退尝试。

设置页提供“测试解密”：先做一次加密/解密往返，再用当前项目中的第一个 `ENC(...)` 验证密钥是否正确。

## 使用

### 工具窗口

打开右侧 **JasyptView** 工具窗口：

- 左树：根节点 → 文件 → 配置项。
- 右表：文件、配置项、密文、明文、状态。
- 顶部：搜索、显示明文、刷新、批量重新加密、设置。
- 底部：当前密钥来源、文件数、条目数、失败数。

双击条目或使用右键菜单可跳转到源文件对应行。查看明文不会修改任何文件。

### 在配置文件中直接看明文

打开 `.yml`、`.yaml` 或 `.properties` 后，`ENC(...)` 右侧会显示解密后的明文。若只看到 `••••••`，说明设置页勾选了“内联提示用 •••••• 代替明文”，取消勾选即可。

内联提示只影响编辑器展示，不会改动文件；关闭“在编辑器内联显示解密结果”后，仍可在工具窗口查看明文。

### 编辑器右键菜单

- **JasyptView: Encrypt selection**：加密选中文本，并用 `ENC(...)` 包裹后替换选区。
- **JasyptView: Decrypt selection**：解密选中的 `ENC(...)` 或裸密文，结果在只读对话框中展示，可复制。

### 批量重新加密

1. 工具窗口点击“批量重新加密”。
2. 输入新密钥并确认。
3. 点击“生成预览”。能解密的条目会显示新密文，失败项会标注原因且不可勾选。
4. 勾选需要更新的条目，点击“开始重新加密”并确认。
5. 插件按文件分组、从后往前替换密文，写回后自动保存并刷新缓存。

重加密沿用当前生效的算法、迭代次数与生成器参数，只更换密钥。写入后可通过编辑器撤销（Ctrl+Z）或 Local History 恢复。

## 性能设计

- 解密结果使用有界 LRU 缓存（4000 条），缓存键包含密钥与全部加密参数的指纹。
- 生效配置缓存 30 秒；设置或项目文件变化时主动失效。
- 项目扫描结果按文件 `modificationStamp` 缓存，未变化的文件不重复解析。
- 扫描在后台单线程执行，连续触发时 150 ms 去抖并取消上一次任务。
- 只扫描内容根下的 `.yml/.yaml/.properties`，跳过 `node_modules`、`build`、`target`、`out`、`.git`，单文件上限 2 MB。
- 内联提示默认最多 500 条，可在设置页调整。

## 安全说明

- 查看与内联提示全程只读，不会改写源文件。
- 密码只存放在 IDE Password Safe，不写入项目配置或插件状态文件。
- 批量重加密是唯一会写文件的入口，必须在对话框中确认，且走 `WriteCommandAction`，可撤销。
- 写回前会校验目标位置的旧密文是否与扫描时一致；文件已变化则跳过该条，避免误改。

## 构建与测试

```powershell
# 编译
.\gradlew.bat compileJava "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA" --console=plain --no-daemon

# 单元测试
.\gradlew.bat test "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA" --console=plain --no-daemon

# 打包
.\gradlew.bat buildPlugin "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA" --console=plain --no-daemon
```

不传 `localIdePath` 时会从配置的 `platformVersion` 下载对应 IntelliJ Platform。

## 目录结构

```text
src/main/java/com/jasyptview/
  actions/     编辑器右键动作
  cache/       LRU 解密缓存
  core/        Jasypt 加解密与参数模型
  editor/      内联提示
  key/         密钥来源、项目配置读取、占位符解析
  scan/        YAML / Properties 扫描与键路径解析
  service/     项目级服务、扫描调度、缓存失效
  settings/    项目设置与设置页
  ui/          工具窗口、表格模型、批量重加密对话框
```

## 已知限制

- 只能识别文本中的 `ENC(...)`（前后缀可配置）；不会解析二进制或加密容器。
- 应用启动命令行 `-Djasypt.encryptor.password=...` 中的密钥对 IDE 进程不可见，需要在插件设置里选择对应来源。
- 自定义 Salt/IV 生成器类必须能被插件类加载器加载；插件内置 Jasypt 1.9.3，未内置 BouncyCastle，非 JCE 算法需自行提供依赖。
- 重新加密不会改变加密参数，只更换密钥。
