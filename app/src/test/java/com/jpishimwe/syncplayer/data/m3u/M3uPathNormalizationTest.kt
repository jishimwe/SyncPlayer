package com.jpishimwe.syncplayer.data.m3u

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class M3uPathNormalizationTest {
    @Test
    fun `absolute unix path is returned unchanged`() {
        val result =
            M3uSongResolver.normalizePath(
                "/storage/emulated/0/Music/a.mp3",
                baseDir = null,
            )
        assertEquals("/storage/emulated/0/Music/a.mp3", result)
    }

    @Test
    fun `relative path is joined with baseDir`() {
        val result = M3uSongResolver.normalizePath("Music/a.mp3", baseDir = "/storage/emulated/0")
        assertEquals("/storage/emulated/0/Music/a.mp3", result)
    }

    @Test
    fun `dot-slash prefix is collapsed`() {
        val result = M3uSongResolver.normalizePath("./Music/a.mp3", baseDir = "/storage/emulated/0")
        assertEquals("/storage/emulated/0/Music/a.mp3", result)
    }

    @Test
    fun `parent-dir navigation resolves correctly`() {
        val result =
            M3uSongResolver.normalizePath(
                "../shared/a.mp3",
                baseDir = "/storage/emulated/0/Music",
            )
        assertEquals("/storage/emulated/0/shared/a.mp3", result)
    }

    @Test
    fun `backslashes are converted to forward slashes`() {
        val result = M3uSongResolver.normalizePath("Music\\a.mp3", baseDir = "/storage/emulated/0")
        assertEquals("/storage/emulated/0/Music/a.mp3", result)
    }

    @Test
    fun `file URI with percent encoding is decoded`() {
        val result = M3uSongResolver.normalizePath("file:///music/a%20b.mp3", baseDir = null)
        assertEquals("/music/a b.mp3", result)
    }

    @Test
    fun `relativize strips baseDir when path is inside it`() {
        val result =
            M3uSongResolver.relativizePath(
                absolutePath = "/storage/emulated/0/Music/a.mp3",
                baseDir = "/storage/emulated/0",
            )
        assertEquals("Music/a.mp3", result)
    }

    @Test
    fun `relativize returns absolute when baseDir is null`() {
        val result =
            M3uSongResolver.relativizePath(
                absolutePath = "/storage/emulated/0/Music/a.mp3",
                baseDir = null,
            )
        assertEquals("/storage/emulated/0/Music/a.mp3", result)
    }

    @Test
    fun `relativize keeps absolute when path is outside baseDir`() {
        val result =
            M3uSongResolver.relativizePath(
                absolutePath = "/storage/emulated/0/OtherVol/a.mp3",
                baseDir = "/storage/emulated/0/Music",
            )
        assertEquals("/storage/emulated/0/OtherVol/a.mp3", result)
    }
}
