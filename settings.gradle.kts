@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "GhostLock"
/* Composite build: the management surface lives in its own build (GPL-3.0). */
includeBuild("third_party/manager") {
    dependencySubstitution {
        substitute(module("com.ghostlock:manager")).using(project(":manager"))
    }
}
include(":app")
include(":profile-core")
