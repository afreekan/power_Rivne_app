# Правила R8/ProGuard для release-збірки «Світло Рівне»

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, Exceptions

# Jsoup: HTML-парсер офіційного сайту (опціональні залежності не використовуються на Android)
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# org.json (є в Android SDK, але деякі бібліотеки компілюються проти окремої залежності)
-keep class org.json.** { *; }
-dontwarn org.json.**

# PDFBox-Android та Harmony: розбір офіційних PDF-довідників адрес
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.harmony.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**

# WorkManager створює Worker-и за ім'ям класу через рефлексію
-keep class * extends androidx.work.ListenableWorker { <init>(...); }

# Glance викликає ActionCallback за ім'ям класу (кнопка оновлення віджета)
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); *; }
-keep class ua.rivne.svitlo.widget.** { *; }

# Компоненти, які система створює за ім'ям класу
-keep class ua.rivne.svitlo.MainActivity { *; }
-keep class ua.rivne.svitlo.notifications.** { *; }
-keep class ua.rivne.svitlo.data.DemoData { *; }
