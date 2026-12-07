plugins {
    id("superizer.compose-library")
}

/**
 * Self-update from GitHub Releases, for a host whose Android build is installed outside any store.
 *
 * A **host** module, like `host`: an app never takes it (02) — whether a build may replace itself is
 * the deployment's decision, not a screen's. And a host takes it only into the build that is not
 * distributed through Google Play: Play forbids an app it distributes to update itself by any other
 * route. That is also why this library declares neither `REQUEST_INSTALL_PACKAGES` nor its
 * receivers in its own manifest — a library manifest is merged into every variant, Play's included.
 * The host's own non-Play manifest declares all three (05 §Updates).
 *
 * The feed and the UI are common; installing is Android only. Other targets have nothing to install
 * with and get no implementation.
 */
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(project(":ui-kit"))
            implementation(libs.kotlinx.serialization.json)
        }
        val desktopTest by getting
        desktopTest.dependencies {
            implementation(compose.desktop.currentOs)
        }
    }
}

android.namespace = "cx.m42.superizer.updates"
