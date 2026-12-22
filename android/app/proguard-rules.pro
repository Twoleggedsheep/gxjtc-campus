# Campus R8 / ProGuard 规则
-keep class com.campus.schedule.MainActivity { *; }
-keep class com.campus.schedule.CampusViewModel { *; }
-keep class com.campus.schedule.widget.** { *; }
-keep class com.campus.schedule.core.** { *; }
-keep class com.campus.schedule.portal.** { *; }
-dontwarn org.json.**
