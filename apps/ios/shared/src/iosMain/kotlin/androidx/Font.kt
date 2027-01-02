package androidx.compose.ui.text.font
fun Font(id: Int, weight: FontWeight = FontWeight.Normal): Font = com.buildplan.preview.Words.font[id].let { name -> androidx.compose.ui.text.platform.Font(name, android.content.Context.one.assets.file("font/$name.ttf").readBytes(), weight) }
