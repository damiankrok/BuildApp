@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
package com.buildplan.ios

import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreLocation.*
import platform.Foundation.NSError
import platform.Foundation.NSItemProvider
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.PhotosUI.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.UserNotifications.*
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** The phone's own sheets and permissions: camera, photographs, files, sharing, place and notes. */
object Phone {
    /** Who the phone answers to while a sheet is open. */
    private var holding: Any? = null
    private val inbox get() = File(android.content.Context.one.cacheDir, "in").also { it.mkdirs() }
    private val outbox get() = File(android.content.Context.one.cacheDir, "out").also { it.mkdirs() }
    private fun main(run: () -> Unit) = dispatch_async(dispatch_get_main_queue(), run)
    private val top: UIViewController? get() {
        val window = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { s -> (s as? UIWindowScene)?.windows?.firstOrNull { (it as UIWindow).isKeyWindow() } as? UIWindow }
        var at = window?.rootViewController
        while (at?.presentedViewController != null) at = at.presentedViewController
        return at
    }
    private fun show(c: UIViewController) { top?.presentViewController(c, true, null) }

    // ---- pictures ------------------------------------------------------------------------------------------------
    fun photograph(to: Uri, heard: (Boolean) -> Unit) {
        val camera = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(camera)) return heard(false)
        val c = UIImagePickerController().apply { sourceType = camera }
        val d = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                val done = image?.let { UIImageJPEGRepresentation(it, 0.92) }?.writeToFile(to.file.path, true) == true
                picker.dismissViewControllerAnimated(true) { holding = null; heard(done) }
            }
            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) = picker.dismissViewControllerAnimated(true) { holding = null; heard(false) }
        }
        holding = d; c.delegate = d; show(c)
    }

    /** At most [most] pictures of the phone's own; 0 asks for no limit. */
    fun pictures(most: Int, heard: (List<Uri>) -> Unit) {
        val c = PHPickerViewController(PHPickerConfiguration().apply { selectionLimit = most.toLong(); filter = PHPickerFilter.imagesFilter() })
        val d = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, null); holding = null
                val got = arrayOfNulls<Uri>(didFinishPicking.size); var left = got.size
                if (left == 0) return heard(emptyList())
                didFinishPicking.forEachIndexed { i, one -> copy((one as PHPickerResult).itemProvider) { u -> main { got[i] = u; if (--left == 0) heard(got.filterNotNull()) } } }
            }
        }
        holding = d; c.delegate = d; show(c)
    }
    /** The file lent is gone when this returns, so it is copied first. */
    private fun copy(from: NSItemProvider, heard: (Uri?) -> Unit) {
        from.loadFileRepresentationForTypeIdentifier(UTTypeImage.identifier) { at, _ -> heard(at?.let(::kept)) }
    }
    private fun kept(at: NSURL): Uri? = try {
        val from = File(requireNotNull(at.path)); val to = File(inbox, "${java.util.UUID.randomUUID()}.${from.extension.ifEmpty { "jpg" }}")
        from.copyTo(to); Uri(to)
    } catch (e: java.io.IOException) { null }
    fun copiedPicture(): Uri? = UIPasteboard.generalPasteboard.image?.let { UIImagePNGRepresentation(it) }?.let { d -> File(inbox, "${java.util.UUID.randomUUID()}.png").takeIf { d.writeToFile(it.path, true) } }?.let(::Uri)

    // ---- files ---------------------------------------------------------------------------------------------------
    fun files(types: Array<String>, many: Boolean, heard: (List<Uri>) -> Unit) {
        val kinds = types.mapNotNull { if (it == "image/*") UTTypeImage else if (it == "*/*") UTTypeItem else UTType.typeWithMIMEType(it) }.ifEmpty { listOf(UTTypeItem) }
        val c = UIDocumentPickerViewController(forOpeningContentTypes = kinds, asCopy = true).apply { allowsMultipleSelection = many }
        listen(c) { all -> heard(all.mapNotNull(::kept)) }
    }
    /** Here a file is written first and its place is asked for after; whoever writes it never knows the difference. */
    fun save(name: String, heard: (Uri?) -> Unit) = heard(Uri(File(outbox, name)))
    fun writing(u: Uri): OutputStream = if (u.file.parentFile != outbox) FileOutputStream(u.file) else object : FileOutputStream(u.file) {
        private var over = false
        override fun close() { super.close(); if (!over) { over = true; main { listen(UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(u.file.path)), asCopy = true)) {} } } }
    }
    private fun listen(c: UIDocumentPickerViewController, heard: (List<NSURL>) -> Unit) {
        val d = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) { holding = null; heard(didPickDocumentsAtURLs.filterIsInstance<NSURL>()) }
            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { holding = null; heard(emptyList()) }
        }
        holding = d; c.delegate = d; show(c)
    }

    // ---- away from the app ---------------------------------------------------------------------------------------
    fun open(i: Intent) {
        val app = UIApplication.sharedApplication
        fun go(t: String) { NSURL.URLWithString(t)?.let { app.openURL(it, emptyMap<Any?, Any>(), null) } }
        when (i.action) {
            "settings" -> go(UIApplicationOpenSettingsURLString)
            // The app cannot start itself again here: it ends, and the next touch of its icon opens it.
            "restart" -> Unit
            else -> {
                val web = i.data?.takeIf { it.web != null }
                if (web != null) return go(requireNotNull(web.web))
                val things = ArrayList<Any>()
                (i.extras[Intent.EXTRA_STREAM] as? Uri ?: i.data)?.let { things.add(NSURL.fileURLWithPath(it.file.path)) }
                (i.extras[Intent.EXTRA_STREAM] as? List<*>)?.forEach { things.add(NSURL.fileURLWithPath((it as Uri).file.path)) }
                (i.extras[Intent.EXTRA_TEXT] as? CharSequence)?.let { things.add(it.toString()) }
                val c = UIActivityViewController(things, null)
                // On an iPad the sheet has to point at something.
                top?.view?.let { v -> c.popoverPresentationController?.sourceView = v; c.popoverPresentationController?.sourceRect = v.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) } }
                show(c)
            }
        }
    }

    // ---- what the phone lets the app do --------------------------------------------------------------------------
    private val places by lazy { CLLocationManager() }
    private var notes = false
    fun learnNotes(then: (Boolean) -> Unit = {}) = UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { s -> main { notes = s?.authorizationStatus == UNAuthorizationStatusAuthorized; then(notes) } }
    private fun near(s: CLAuthorizationStatus) = s == kCLAuthorizationStatusAuthorizedWhenInUse || s == kCLAuthorizationStatusAuthorizedAlways
    fun allows(what: String) = when (what) { android.Manifest.permission.ACCESS_COARSE_LOCATION -> near(places.authorizationStatus); android.Manifest.permission.POST_NOTIFICATIONS -> notes; else -> true }
    fun askFor(what: String, heard: (Boolean) -> Unit) = when (what) {
        android.Manifest.permission.ACCESS_COARSE_LOCATION -> if (places.authorizationStatus != kCLAuthorizationStatusNotDetermined) heard(allows(what)) else {
            places.delegate = Places(asked = { heard(it) }).also { holding = it }
            places.requestWhenInUseAuthorization()
        }
        android.Manifest.permission.POST_NOTIFICATIONS -> UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { yes, _ -> main { notes = yes; heard(yes) } }
        else -> heard(true)
    }
    fun where(heard: (android.location.Location?) -> Unit) {
        places.desiredAccuracy = kCLLocationAccuracyKilometer
        places.delegate = Places(found = heard).also { holding = it }
        places.requestLocation()
    }
    private class Places(private val asked: ((Boolean) -> Unit)? = null, private val found: ((android.location.Location?) -> Unit)? = null) : NSObject(), CLLocationManagerDelegateProtocol {
        private var over = false
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            if (asked == null || over || manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) return
            over = true; asked.invoke(near(manager.authorizationStatus))
        }
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            if (over) return
            over = true; found?.invoke((didUpdateLocations.lastOrNull() as? CLLocation)?.coordinate?.useContents { android.location.Location(latitude, longitude) })
        }
        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) { if (!over) { over = true; found?.invoke(null) } }
    }
}
