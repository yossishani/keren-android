# kotlinx.serialization and OkHttp ship their own R8 rules; the API models are kept by the serializer plugin.
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn org.slf4j.**
