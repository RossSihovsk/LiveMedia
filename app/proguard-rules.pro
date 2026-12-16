# Keep system-bound components and broadcast receivers instantiated by Android framework
-keep class com.ross.livemedia.notification.MediaNotificationListenerService { *; }
-keep class com.ross.livemedia.notification.MediaActionReceiver { *; }
-keep class com.ross.livemedia.qs.QSStateListener { *; }
-keep class com.ross.livemedia.media.OutputSwitcherActivity { *; }
