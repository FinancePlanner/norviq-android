# The interceptors look these up on Retrofit methods at run time. R8 drops an annotation it takes for
# unused, without a warning: the release build would then end the session on a 401 that is only an
# answer, or send a token with a sign-in call.
-keep,allowobfuscation @interface org.norviq.core.network.MfaCapable
-keep,allowobfuscation @interface org.norviq.core.network.NoAuth
-keep,allowobfuscation @interface org.norviq.core.network.UnauthorizedIsAnswer
