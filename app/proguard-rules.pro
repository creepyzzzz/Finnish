# Mochi ships its own consumer rules. Room, Glance and WorkManager ship theirs.

# Glance runs widget ActionCallbacks by class name (Class.forName + no-arg constructor) from a broadcast.
# Glance's own rule keeps the class but not its constructor, so keep both explicitly.
-keep class com.basharat.neet.widget.ToggleTaskAction { <init>(); *; }
-keep class * extends androidx.glance.appwidget.action.ActionCallback { <init>(); }

# Widget provider and broadcast receivers are named in the manifest (AAPT keeps them); kept here as well so a
# rename in code can never silently drop them.
-keep class com.basharat.neet.widget.TodayWidgetReceiver { <init>(); }
-keep class com.basharat.neet.widget.DayChangeReceiver { <init>(); }

# Glance serialises its layout config with a shaded protobuf-lite that reads fields by reflection.
# glance-appwidget ships this rule; repeated so a future Glance bump can't regress it.
-keepclassmembers class * extends androidx.glance.appwidget.protobuf.GeneratedMessageLite { <fields>; }

# Activities are named in the manifest (AAPT keeps them). v0.8.0: the launcher aliases target LauncherActivity by name,
# and the widget starts MainActivity by class; kept explicitly so a rename in code can never silently drop them.
-keep class com.basharat.neet.MainActivity { <init>(); }
-keep class com.basharat.neet.LauncherActivity { <init>(); }

# v0.26.0: widget ticks are direct broadcasts to Glance's ActionCallbackBroadcastReceiver (no collection, no
# ActionTrampolineActivity). It is named in Glance's manifest (AAPT keeps it); kept here as well.
-keep class androidx.glance.appwidget.action.ActionCallbackBroadcastReceiver { <init>(); }
