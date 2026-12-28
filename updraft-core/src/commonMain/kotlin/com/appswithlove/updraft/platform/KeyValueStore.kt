package com.appswithlove.updraft.platform

interface KeyValueStore {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

expect fun createKeyValueStore(name: String): KeyValueStore
