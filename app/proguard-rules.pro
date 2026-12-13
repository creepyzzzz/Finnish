# Mochi ships its own consumer rules. Room, Glance and WorkManager ship theirs.
# Glance ActionCallbacks and Workers are instantiated by class name.
-keep class com.basharat.neet.widget.** extends androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class com.basharat.neet.widget.** extends androidx.work.ListenableWorker { <init>(...); }
