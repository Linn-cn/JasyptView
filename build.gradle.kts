plugins {
    id("java")
    alias(libs.plugins.intellijPlatform)
}

group = "com.jasyptview"
version = "0.1.5"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(
            providers.gradleProperty("javaToolchainVersion").getOrElse("25").toInt()
        ))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

repositories {
    mavenLocal()
    // Offline fallback for machines whose JVM cannot negotiate TLS with Maven Central.
    val userMavenRepository = file("D:/maven/repositorys")
    if (userMavenRepository.isDirectory) {
        maven { url = userMavenRepository.toURI() }
    }
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    implementation("org.jasypt:jasypt:1.9.3")
    testImplementation("junit:junit:4.13.2")

    intellijPlatform {
        val localIdePath = providers.gradleProperty("localIdePath")
        if (localIdePath.isPresent) {
            local(localIdePath)
        } else {
            intellijIdea(providers.gradleProperty("platformVersion"))
        }

        bundledPlugin("com.intellij.properties")
        bundledPlugin("org.jetbrains.plugins.yaml")
    }
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
        }

        changeNotes = """
            <b>0.1.5</b><br/>
            <ul>
                <li>UI language follows the IDE (English / Chinese)<br/>界面语言跟随 IDE（中文 / 英文）</li>
                <li>Plugin language can be selected manually in Settings<br/>可在设置中手动选择插件语言</li>
            </ul>
            <b>0.1.4</b><br/>
            <ul>
                <li>Fixed inline plaintext registration for YAML and Properties<br/>修复 YAML/Properties 配置文件中不显示内联明文的问题</li>
                <li>Clearer key source descriptions and plaintext display options<br/>重做密钥来源说明与明文显示选项</li>
                <li>Tool window background and splitter polish<br/>优化工具窗口背景与分隔条</li>
                <li>Fixed inline plaintext shifted by CRLF files<br/>修复 CRLF 换行文件中内联明文错行的问题</li>
                <li>Plaintext shown by default in the tool window<br/>工具窗口默认直接显示明文</li>
                <li>Fixed editor menu showing raw action keys<br/>修复编辑器右键菜单显示原始文案 key 的问题</li>
                <li>Retry key resolution after indexing finishes<br/>修复启动后短暂提示找不到密钥、需等待一段时间才恢复的问题</li>
            </ul>
        """.trimIndent()
    }
}

tasks {
    wrapper {
        gradleVersion = providers.gradleProperty("gradleVersion").get()
    }
}
