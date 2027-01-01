# Nothing reflective in this app: no JSON model classes, no Retrofit.
-dontwarn org.json.**
-keepclassmembers class * implements android.os.Parcelable { *; }
