package io.luftaquila.hometty.core

/** Quoting for shell code the launcher writes itself. The launcher never parses shell text. */
object Shell {
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun render(arguments: List<String>) = arguments.joinToString(" ", transform = ::quote)

    /** A reference to the positional parameters: $1, ${1}, $@, $*, $#. */
    private val positional = Regex("""\$\{?[0-9@*#]""")

    /** Whether [body] expands the positional parameters (not quoted, not escaped). */
    private fun usesArguments(body: String): Boolean {
        val expanded = StringBuilder()
        var quoted = false
        var i = 0
        while (i < body.length) {
            val c = body[i]
            when {
                quoted -> {
                    if (c == '\'') quoted = false
                    expanded.append(' ')
                }
                c == '\\' && i + 1 < body.length -> {
                    expanded.append("  ")
                    i++
                }
                c == '\'' -> {
                    quoted = true
                    expanded.append(' ')
                }
                else -> expanded.append(c)
            }
            i++
        }
        return positional.containsMatchIn(expanded)
    }

    /** Shell code that runs alias [body] with the alias's own arguments. */
    fun alias(name: String, body: String): String {
        val quoted = quote(name)
        val arguments = if (usesArguments(body)) "" else " \"\$@\""
        return "case \":\${HOMETTY_ALIAS_CHAIN-}\" in *:$quoted)\n" +
            "  case \":\$PATH:\" in *:\"\${HOMETTY_COMMANDS:-/}\":*)\n" +
            "    PATH=\$(IFS=:; p=; for d in \$PATH; do " +
            "[ \"\$d\" = \"\$HOMETTY_COMMANDS\" ] || p=\"\$p\${p:+:}\$d\"; done; printf %s \"\$p\")\n" +
            "    export PATH; exec $quoted \"\$@\";;\n" +
            "  esac;;\n" +
            "esac\n" +
            "case \":\${HOMETTY_ALIAS_CHAIN-}:\" in *:$quoted:*) " +
            "printf '%s\\n' ${quote("$name: alias cycle")} >&2; exit 1;; esac\n" +
            "export HOMETTY_ALIAS_CHAIN=\"\${HOMETTY_ALIAS_CHAIN-}:\"$quoted\n" +
            "IFS=; set -f\n" +
            body + arguments
    }
}
