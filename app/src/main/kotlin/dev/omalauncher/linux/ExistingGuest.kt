package dev.omalauncher.linux

import java.io.File

internal fun hasInstalledArch(rootfs: File): Boolean =
    File(rootfs, "usr/bin/bash").isFile &&
        File(rootfs, "usr/bin/foot").isFile &&
        File(rootfs, "usr/bin/pacman").isFile &&
        File(rootfs, "var/lib/pacman/local/ALPM_DB_VERSION").isFile &&
        File(rootfs, "etc/machine-id").length() in 1..64

internal fun hasExistingGuestData(rootfs: File): Boolean =
    hasInstalledArch(rootfs) || File(rootfs, "root").list()?.any { it !in defaultRootFiles } == true

private val defaultRootFiles = setOf(".bashrc", ".bash_profile", ".bash_logout")
