# Native JNI exports contain the JVM class and method names.
-keep class com.example.videoparser.core.RustCore { *; }
# The GIF encoder requests one decoded frame at a time through the standard Java interface.
-keepclassmembers class * implements java.util.function.IntFunction { public java.lang.Object apply(int); }

# Gson reads these small Rust bridge DTOs by field name. Keep only their
# reflective fields/constructors; unused Kotlin helpers remain removable.
-keep,allowoptimization class com.example.videoparser.core.DouyinMedia { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.core.MergedVariants { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.core.BiliView { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.core.BiliPlay { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.core.XMedia { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.core.PixivMedia { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.link.ParsedLink { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.model.MediaVariant { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.model.MediaImage { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.model.AuthorPost { <fields>; <init>(...); }
-keep,allowoptimization class com.example.videoparser.model.AuthorPage { <fields>; <init>(...); }
