# Compose, AndroidX and Haze ship their own consumer rules.
# Keep the tile and service class names stable for the manifest (R8 does this
# automatically for manifest entries; listed here for clarity).
-keep class com.provasish.bypasscharging.service.** { *; }
