package androidx.compose.ui.graphics
fun android.graphics.Bitmap.asImageBitmap(): ImageBitmap = skia.asComposeImageBitmap()
fun ImageBitmap.asAndroidBitmap(): android.graphics.Bitmap = android.graphics.Bitmap(asSkiaBitmap())
fun android.graphics.RenderEffect.asComposeRenderEffect(): RenderEffect = filter.asComposeRenderEffect()
fun Path.asAndroidPath(): android.graphics.Path = android.graphics.Path(asSkiaPath())
