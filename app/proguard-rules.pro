# Keep Chaquopy Python bridge classes intact under R8 minification.
-keep class com.chaquo.python.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep our app entry points & Parcelable/Serializable models if accessed via reflection.
-keep class com.pynb.app.PyNbApplication { *; }
-keep class com.pynb.app.MainActivity { *; }
-keep class com.pynb.app.data.OtaUpdateJobService { *; }
