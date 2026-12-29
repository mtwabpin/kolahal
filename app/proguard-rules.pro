# LuaJava calls back into Java through JNI and reflection.
-keep class party.iroiro.luajava.** { *; }
# quickjs-kt bridges through JNI.
-keep class com.dokar.quickjs.** { *; }
# Remote WorkManager worker is instantiated by class name in the :script process.
-keep class com.mtwabpin.kolahal.script.ScriptWorker { *; }
# META-INF/services names both: the rules of `when` find the class that runs them there (rules/RuleHost.kt).
-keep interface com.mtwabpin.kolahal.rules.RuleHost
-keep class com.mtwabpin.kolahal.terminal.RuleRunner { <init>(); }
