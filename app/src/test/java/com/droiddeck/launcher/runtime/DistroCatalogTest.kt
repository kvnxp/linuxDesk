package com.droiddeck.launcher.runtime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DistroCatalogTest {
    @Test fun bundledJsonListsImageAndBasesWithDesktops() {
        val entries = DistroCatalog.load(RuntimeEnvironment.getApplication())
        assertEquals(listOf("ubuntu", "ubuntu-base", "debian"), entries.map { it.id })
        val debian = entries.single { it.id == "debian" }
        assertEquals(LinuxRuntimeInstaller.KIND_DOCKER, debian.kind)
        assertEquals("library/debian:trixie", debian.dockerImage)
        assertEquals(listOf("kde", "gnome", "xfce", "lxqt"), debian.desktops.map { it.id })
        assertTrue(debian.desktops.single { it.id == "kde" }.apt!!.contains("kde-plasma-desktop"))
        val ubuntuBase = entries.single { it.id == "ubuntu-base" }
        assertEquals("gz", ubuntuBase.format)
        assertEquals(3_509_2106L, ubuntuBase.pinnedSize)
        assertEquals("5a1906794ced63a71a8119c3f211ef5f0bbe0a243001b4bbd41fdf80c5b219fd", ubuntuBase.pinnedSha256)
    }

    @Test fun registryManifestParsingPicksArm64Layers() {
        val index = """{"manifests":[
            {"digest":"sha256:amd","platform":{"architecture":"amd64","os":"linux"}},
            {"digest":"sha256:arm","platform":{"architecture":"arm64","os":"linux"}}
        ]}"""
        assertEquals("sha256:arm", DockerRegistry.pickArchDigest(index))
        val manifest = """{"layers":[
            {"digest":"sha256:aaa","size":100,"mediaType":"application/vnd.oci.image.layer.v1.tar+gzip"},
            {"digest":"sha256:bbb","size":250}
        ]}"""
        val layers = DockerRegistry.parseLayers(manifest)
        assertEquals(2, layers.size)
        assertEquals(350L, DockerRegistry.totalSize(layers))
        assertEquals("library/debian" to "trixie", DockerRegistry.splitReference("library/debian:trixie"))
    }

    @Test fun whiteoutsDeleteAndClear() {
        val root = createTempDir("whiteout")
        try {
            val keep = File(root, "a/keep.txt").apply { parentFile.mkdirs(); writeText("x") }
            val gone = File(root, "a/gone.txt").apply { writeText("x") }
            val clearDir = File(root, "b").apply { mkdirs() }
            File(clearDir, "old.txt").writeText("x")
            assertTrue(LinuxRuntimeInstaller.applyWhiteout(root, "a/.wh.gone.txt"))
            assertFalse(gone.exists())
            assertTrue(keep.exists())
            assertTrue(LinuxRuntimeInstaller.applyWhiteout(root, "b/.wh..wh..opq"))
            assertEquals(0, clearDir.list()?.size)
            assertFalse(LinuxRuntimeInstaller.applyWhiteout(root, "a/keep.txt"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun aBaseNeedsBash() {
        val root = createTempDir("base")
        try {
            assertFalse(LinuxRuntimeInstaller.isValidBase(root))
            File(root, "usr/bin").mkdirs()
            File(root, "usr/bin/bash").writeText("")
            assertTrue(LinuxRuntimeInstaller.isValidBase(root))
        } finally {
            root.deleteRecursively()
        }
    }
}
