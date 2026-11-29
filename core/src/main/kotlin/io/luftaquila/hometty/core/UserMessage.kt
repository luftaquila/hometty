package io.luftaquila.hometty.core

/** A locale-independent error; its key and arguments resolve when shown. */
class UserMessage(val key: String, vararg val arguments: Any) : IllegalArgumentException(key)

fun requireMessage(condition: Boolean, key: String, vararg arguments: Any) {
    if (!condition) throw UserMessage(key, *arguments)
}
