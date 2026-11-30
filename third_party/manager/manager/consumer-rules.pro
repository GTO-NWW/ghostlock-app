# The JNI bridge resolves these two types by name from libkernelsu.so
# (Java_me_weishu_kernelsu_Natives_* exports and GetFieldID on Profile's fields),
# so R8 must neither rename nor remove them.
-keep class me.weishu.kernelsu.Natives { *; }
-keep class me.weishu.kernelsu.Natives$Profile { *; }
-keepclassmembers class me.weishu.kernelsu.Natives$Profile { <fields>; }
