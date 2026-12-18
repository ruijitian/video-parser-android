package com.example.videoparser

import com.example.videoparser.model.VideoPlatform

internal fun shouldShowStandaloneMediaDetails(
    platform: VideoPlatform,
    imageCount: Int,
    hasVideoVariants: Boolean
): Boolean = imageCount <= 1 || (platform == VideoPlatform.X && hasVideoVariants)
