@file:Suppress("UnstableApiUsage")

include(":app")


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
        /* ShiplyPro SDK (com.tencent.shiply) and the pinned com.tencent:mmkv:1.0.22 it
         * pulls in are published on Tencent's public CNB package registry, not Maven
         * Central. Content-filtered to the com.tencent group so every other dependency
         * keeps using the two upstream repositories. */
        maven {
            url = uri("https://maven.cnb.cool/tencent-tds/shiply-public/-/packages/")
            mavenContent {
                includeGroupAndSubgroups("com.tencent")
            }
        }
    }
}

rootProject.name = "GhostLock"
/* Composite build: the management surface lives in its own build (GPL-3.0). */
includeBuild("third_party/manager") {
    dependencySubstitution {
        substitute(module("com.ghostlock:manager")).using(project(":manager"))
    }
}
include(":ghostlock")
include(":profile-core")
include(":shell")
include(":drta")
