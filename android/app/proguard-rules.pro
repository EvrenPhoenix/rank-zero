# Retrofit, OkHttp, kotlinx.serialization, Hilt and Room ship their own R8 rules.
# Keep our @Serializable DTOs' generated serializers (belt and braces).
-keepclassmembers class app.rankzero.**$$serializer { *; }
-keepclasseswithmembers class app.rankzero.** { kotlinx.serialization.KSerializer serializer(...); }
