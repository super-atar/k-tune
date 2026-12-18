package com.metrolist.shared.utils

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.metrolist.shared.settings.PodcastImages

/** Refuses to load pictures that belong to approved podcast channels; screens then show their placeholder. */
class PodcastImageInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String
        if (!PodcastImages.isMarked(url)) return chain.proceed()
        return ErrorResult(image = null, request = chain.request, throwable = IllegalStateException("Podcast pictures are hidden"))
    }
}
