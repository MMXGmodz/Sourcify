package com.metrolist.music.soundcloud

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Dimension
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class SoundCloudArtworkInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val source = chain.request.data as? String ?: return chain.proceed()
        if (!source.contains(".sndcdn.com/")) return chain.proceed()
        val width = (chain.size.width as? Dimension.Pixels)?.px
        val height = (chain.size.height as? Dimension.Pixels)?.px
        val compact = maxOf(width ?: 0, height ?: 0) in 1..500
        val candidates = artworkCandidates(source, compact)
        for (url in candidates.dropLast(1)) {
            currentCoroutineContext().ensureActive()
            val result = chain.withRequest(chain.request.newBuilder().data(url).build()).proceed()
            if (result !is ErrorResult) return result
        }
        return chain.withRequest(chain.request.newBuilder().data(candidates.last()).build()).proceed()
    }
}
