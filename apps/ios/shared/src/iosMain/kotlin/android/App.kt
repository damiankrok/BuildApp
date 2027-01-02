package android.app

import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationDidReceiveMemoryWarningNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification

class Activity
class ActivityManager { val isLowRamDevice = false }
class Application : android.content.Context() {
    interface ActivityLifecycleCallbacks {
        fun onActivityCreated(activity: Activity, state: android.os.Bundle?); fun onActivityStarted(activity: Activity); fun onActivityResumed(activity: Activity); fun onActivityPaused(activity: Activity)
        fun onActivityStopped(activity: Activity); fun onActivitySaveInstanceState(activity: Activity, state: android.os.Bundle); fun onActivityDestroyed(activity: Activity)
    }
    private val lives = ArrayList<ActivityLifecycleCallbacks>(); private val calls = ArrayList<android.content.ComponentCallbacks2>(); private val only = Activity()
    init {
        fun on(name: String?, run: () -> Unit) { NSNotificationCenter.defaultCenter.addObserverForName(name, null, NSOperationQueue.mainQueue) { run() } }
        on(UIApplicationWillEnterForegroundNotification) { lives.toList().forEach { it.onActivityStarted(only) } }
        on(UIApplicationDidEnterBackgroundNotification) { lives.toList().forEach { it.onActivityStopped(only) } }
        on(UIApplicationDidReceiveMemoryWarningNotification) { calls.toList().forEach { it.onLowMemory() } }
    }
    fun registerActivityLifecycleCallbacks(c: ActivityLifecycleCallbacks) { lives.add(c) }
    fun unregisterActivityLifecycleCallbacks(c: ActivityLifecycleCallbacks) { lives.remove(c) }
    fun registerComponentCallbacks(c: android.content.ComponentCallbacks2) { calls.add(c) }
    fun unregisterComponentCallbacks(c: android.content.ComponentCallbacks2) { calls.remove(c) }
}
