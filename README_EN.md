# JasyptView

An IntelliJ IDEA plugin for Spring Boot projects. It keeps a Jasypt key per project, shows decrypted `ENC(...)` values without touching the source files, and re-encrypts the whole project when the key changes.

## Features

- **Inline decryption** for `.yml`, `.yaml`, and `.properties`. Click a hint to copy the plaintext.
- **UI language** follows the IDE by default and can be fixed to English or Simplified Chinese in Settings.
- **Tool window** listing every encrypted value grouped by file, with search, show/hide plaintext, copy, and navigation back to the source line.
- **Per-project key sources**: IDE Password Safe, project configuration, key file, environment variable, JVM system property, and auto detection.
- **Jasypt-compatible parameters**: algorithm, key obtention iterations, salt/IV generators, output type, and custom prefix/suffix; detected from project configuration or set manually.
- **Bulk re-encryption** with preview, per-entry selection, in-place writes through `WriteCommandAction`, and undo support.
- **Performance**: LRU decrypt cache, 30-second effective-config cache, scan cache by file modification stamp, background scanning with 150 ms debounce, 2 MB per-file limit.

## Install

1. Run `.\gradlew.bat buildPlugin "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA"`.
2. In IDEA open **Settings → Plugins → ⚙ → Install Plugin from Disk...**.
3. Select `build/distributions/JasyptView-0.1.5.zip` and restart.

Requires IntelliJ IDEA 2026.3 (build 263) or newer. The plugin is compiled to Java 25 bytecode.

## Configure the key

Open **Settings → Tools → JasyptView**.

The language selector at the top follows the IDE by default. You can also fix it to English or Simplified Chinese;
restart the IDE for the change to take full effect.

| Source | Behavior |
| --- | --- |
| Auto detect (default, recommended) | IDE Password Safe → project configuration → key file (when a path is set) → environment variable → system property |
| IDE Password Safe | The password is stored only in the IDE, never in project files |
| Project configuration | Reads `jasypt.encryptor.password` from `jasypt.properties`, `jasypt.yml/yaml`, `application*.yml/yaml/properties`, `bootstrap*`, `.env*`; also supports `jasypt.encryptor.password-file` |
| Key file | Reads `jasypt.encryptor.password=...`, `password=...`, YAML key/value, or the first plain line; crypto overrides in the file are also honored |
| Environment variable | Defaults to `JASYPT_ENCRYPTOR_PASSWORD`, customizable |
| System property | Defaults to `jasypt.encryptor.password`, customizable |

Values may contain Spring-style placeholders: `${VAR}`, `${VAR:default}`, `${env:VAR}`, `${sys:property}`.

**Project files** are discovered automatically (`jasypt.properties`, `application*.yml/properties`, `bootstrap*`, `.env*`). **Key file** reads only the one file you choose, and that path may point outside the project. **Environment variable** and **system property** read the IDE process, not the Spring Boot application; restart the IDE after changing them.

> In auto-detect mode the Password Safe wins. Clear the saved password after changing the project key, otherwise the old key keeps being used.

Detected crypto parameters:

```properties
jasypt.encryptor.algorithm=PBEWITHHMACSHA512ANDAES_256
jasypt.encryptor.key-obtention-iterations=1000
jasypt.encryptor.salt-generator-classname=org.jasypt.salt.RandomSaltGenerator
jasypt.encryptor.iv-generator-classname=org.jasypt.iv.RandomIvGenerator
jasypt.encryptor.string-output-type=base64
jasypt.encryptor.property.prefix=ENC(
jasypt.encryptor.property.suffix=)
```

The settings page offers a **Test decryption** action: it performs an encrypt/decrypt round trip, then decrypts the first `ENC(...)` value found in the project.

## Usage

- Open the **JasyptView** tool window on the right; the tree groups values by file, the table shows file/key/ciphertext/plaintext/status. Double-click to navigate.
- Editor context menu: **JasyptView: Encrypt selection** / **JasyptView: Decrypt selection**.
- **Bulk re-encryption**: enter the new password, generate a preview, select entries, confirm. Ciphertexts are replaced from the end of each file, saved, and can be undone.
- Inline plaintext appears after `ENC(...)` in YAML and Properties editors. If you only see `••••••`, clear "Replace inline plaintext with ••••••" in the settings.

Viewing plaintext never modifies files. Re-encryption is the only write path and is undoable.

## Build

```powershell
.\gradlew.bat test "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA" --console=plain --no-daemon
.\gradlew.bat buildPlugin "-PlocalIdePath=D:\JetBrains\Toolbox\IntelliJ IDEA" --console=plain --no-daemon
```

## Limitations

- Only textual `ENC(...)` tokens are recognized; prefix/suffix are configurable.
- JVM arguments passed to the application process are not visible to the IDE; configure the matching source in the plugin instead.
- Custom salt/IV generator classes must be loadable by the plugin classloader. Jasypt 1.9.3 is bundled; BouncyCastle is not.
- Re-encryption keeps the current crypto parameters and only changes the password.
