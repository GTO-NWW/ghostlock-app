@file:Suppress("UnstableApiUsage")

/* Included build for the KernelSU management surface (GPL-3.0, see LICENSE).
 * Kept separate from the app build so the licence boundary is a directory
 * boundary: nothing here may reference com.ghostlock.app.*. */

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

rootProject.name = "ghostlock-manager"
include(":manager")

/* The host project keeps the SDK path in its machine-specific local.properties;
 * a composite build resolves the SDK from its own root, so mirror the file once
 * (gitignored, machine specific). */
val hostLocal = file("../../local.properties")
val ownLocal = file("local.properties")
if (!ownLocal.exists() && hostLocal.isFile) {
    hostLocal.copyTo(ownLocal)
}
