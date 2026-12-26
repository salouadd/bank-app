# Règles R8 de l'application Tadbir (release). Retrofit, OkHttp, kotlinx.serialization et Hilt
# fournissent leurs propres règles ; celles-ci couvrent ce qui est propre à l'application.

# Traces d'erreur lisibles avec mapping.txt, sans révéler les noms des fichiers sources
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Retrofit lit les annotations et les types génériques des interfaces d'API (suspend fun, List<T>...)
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
-keep,allowobfuscation interface com.neobank.mobile.**.*ApiService
-keepclassmembers,allowobfuscation interface com.neobank.mobile.**.*ApiService {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response

# kotlinx.serialization : le convertisseur Retrofit retrouve le sérialiseur de chaque DTO par réflexion
-keepclassmembers @kotlinx.serialization.Serializable class com.neobank.mobile.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.neobank.mobile.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.neobank.mobile.**$$serializer { *; }
