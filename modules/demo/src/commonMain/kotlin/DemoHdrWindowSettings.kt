package top.ltfan.m3x.demo

import androidx.compose.runtime.Composable

@Composable internal expect fun ApplyDemoHdrWindowSettings(enabled: Boolean, headroom: Float)

internal expect val hdrAndroidApi: Int
