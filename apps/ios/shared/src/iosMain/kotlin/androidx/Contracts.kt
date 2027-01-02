package androidx.activity.result.contract
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import com.buildplan.ios.Phone
object ActivityResultContracts {
    interface Ask<I, O> { fun ask(input: I, heard: (O) -> Unit) }
    class TakePicture : Ask<Uri, Boolean> { override fun ask(input: Uri, heard: (Boolean) -> Unit) = Phone.photograph(input, heard) }
    class GetMultipleContents : Ask<String, List<Uri>> { override fun ask(input: String, heard: (List<Uri>) -> Unit) = Phone.pictures(0, heard) }
    class PickMultipleVisualMedia(private val most: Int) : Ask<PickVisualMediaRequest, List<Uri>> { override fun ask(input: PickVisualMediaRequest, heard: (List<Uri>) -> Unit) = Phone.pictures(most, heard) }
    class PickVisualMedia : Ask<PickVisualMediaRequest, Uri?> { override fun ask(input: PickVisualMediaRequest, heard: (Uri?) -> Unit) = Phone.pictures(1) { heard(it.firstOrNull()) }; object ImageOnly }
    class OpenMultipleDocuments : Ask<Array<String>, List<Uri>> { override fun ask(input: Array<String>, heard: (List<Uri>) -> Unit) = Phone.files(input, true, heard) }
    class OpenDocument : Ask<Array<String>, Uri?> { override fun ask(input: Array<String>, heard: (Uri?) -> Unit) = Phone.files(input, false) { heard(it.firstOrNull()) } }
    class CreateDocument(private val type: String) : Ask<String, Uri?> { override fun ask(input: String, heard: (Uri?) -> Unit) = Phone.save(input, heard) }
    class RequestPermission : Ask<String, Boolean> { override fun ask(input: String, heard: (Boolean) -> Unit) = Phone.askFor(input, heard) }
}
