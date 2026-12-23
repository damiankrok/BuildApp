package com.buildplan.preview.photos

import androidx.core.content.FileProvider

/** Hands the system's camera the one file it may write to. A class of its own: the manifest knows providers by it. */
class PhotoFileProvider : FileProvider()
