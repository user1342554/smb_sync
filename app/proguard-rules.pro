# Add project specific ProGuard rules here.

# Keep SMB library classes
-keep class com.hierynomus.** { *; }
-keep class jcifs.** { *; }

# Keep Gson serialized classes
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.smb.sync.data.credentials.Credential { *; }
