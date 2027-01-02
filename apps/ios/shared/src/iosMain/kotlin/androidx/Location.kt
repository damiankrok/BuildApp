package androidx.core.location
object LocationManagerCompat { fun getCurrentLocation(m: android.location.LocationManager, by: String, signal: android.os.CancellationSignal, on: Any?, heard: (android.location.Location?) -> Unit) = com.buildplan.ios.Phone.where(heard) }
