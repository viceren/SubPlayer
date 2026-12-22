pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // sherpa-onnx 的 Android AAR 只发在 GitHub Releases（不在 Maven Central），
        // 用 ivy 仓库直连 release 资产，避免把 40MB+ 的 AAR 提交进仓库。
        ivy {
            name = "SherpaOnnxReleases"
            url = uri("https://github.com/k2-fsa/sherpa-onnx/releases/download")
            patternLayout {
                artifact("v[revision]/[module]-[revision].[ext]")
            }
            metadataSources { artifact() }
            content { includeGroup("k2-fsa.sherpa") }
        }
    }
}

rootProject.name = "SubPlayerReplica"

include(":app")
include(":core:common")
include(":core:data")
include(":core:network")
include(":core:download")
include(":core:subtitle")
include(":core:ai")
include(":core:mpv")
include(":core:danmu")
