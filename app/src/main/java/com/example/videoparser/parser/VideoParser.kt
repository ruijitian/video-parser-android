package com.example.videoparser.parser

import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseResult

interface VideoParser { suspend fun parse(link: VideoLink): ParseResult }
