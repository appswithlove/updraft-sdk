package com.appswithlove.updraft

/** Shared between the Updraft modules. Not for apps, it can change at any time. */
@RequiresOptIn
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class InternalUpdraftApi
