package com.mrl.pixiv.common.repository.manga

internal actual fun loadMangaVisionLibrary() {
    System.loadLibrary("pipixiv_vision")
}
