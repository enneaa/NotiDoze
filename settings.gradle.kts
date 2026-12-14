pluginManagement {
    // 国内默认走阿里云镜像；CI / 海外环境用环境变量 NOTIDOZE_ALIYUN_MIRROR=false
    // （或 -Dnotidoze.aliyunMirror=false）关闭，避免镜像不可达时构建直接失败。
    val useAliyunMirror = (
        System.getenv("NOTIDOZE_ALIYUN_MIRROR")
            ?: System.getProperty("notidoze.aliyunMirror", "true")
        ).toBoolean()
    repositories {
        if (useAliyunMirror) {
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/google")
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val useAliyunMirror = (
        System.getenv("NOTIDOZE_ALIYUN_MIRROR")
            ?: System.getProperty("notidoze.aliyunMirror", "true")
        ).toBoolean()
    repositories {
        if (useAliyunMirror) {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/central")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "notidoze"
include(":app")
