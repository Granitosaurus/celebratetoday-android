# kotlinx.serialization: keep the generated serializers of the JSON models.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class app.celebratetoday.core.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.celebratetoday.core.**$$serializer { *; }

# Glance creates the widget's action callbacks by name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
