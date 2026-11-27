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
    }
}

rootProject.name = "YukKurir"
include(":core")      // kode bersama: model, Firebase, peta, UI umum
include(":customer")  // aplikasi YUK KURIR (Pelanggan)
include(":driver")    // aplikasi YUK KURIR Mitra (Kurir)
