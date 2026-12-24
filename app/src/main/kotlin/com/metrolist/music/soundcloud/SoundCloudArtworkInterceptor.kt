package com.metrolist.music.soundcloud

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult

internal class SoundCloudArtworkInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val source = chain.request.data as? String ?: return chain.proceed()
        val original = soundCloudArtwork(source) ?: return chain.proceed()
        val result = chain.withRequest(chain.request.newBuilder().data(original).build()).proceed()
        if (result !is ErrorResult) return result
        val fallback = soundCloudArtwork(source, original = false)
        return if (fallback != null && fallback != original) chain.withRequest(chain.request.newBuilder().data(fallback).build()).proceed() else result
    }
}
