package io.luftaquila.hometty.core

/** The home shell's setup script: prompt, history, launcher functions and .shrc. */
object ShellSetup {
    /** The script for [prefs]; [notice] prints when the shell starts, [version] in the hints. */
    fun script(prefs: SettingsSnapshot, version: String, notice: String? = null): String =
        buildString {
            append(ShellPrompt.setup(prefs))
            if (notice != null) append("case \"\$-\" in *i*) printf '%s\\n\\n' ${Shell.quote(notice)};; esac\n")
            // The setting's maximum is BusyBox's build limit.
            val shellHistory = prefs[Settings.historyLimit]
            if (prefs[Settings.historyEnabled])
                append(
                    "export HISTFILE=\"\$HOMETTY_DATA/.sh_history\" HISTSIZE=$shellHistory HISTFILESIZE=$shellHistory\n"
                )
            else append("unset HISTFILE; HISTSIZE=0\n")
            // BusyBox ash: UTF-8 line editing, job control, history and completion.

            append(
                "su() { hometty __root && command /system/bin/sh -c 'command su \"\$@\"' sh \"\$@\"; }\n"
            )
            // help, alias and unalias are the launcher's; .shrc aliases stay plain.
            append("help() { hometty help \"\$@\"; }\n")
            // calc turns file name expansion off for its line, so * is arithmetic.
            append("command alias calc='set -f; __hometty_calc'\n")
            append("__hometty_calc() { set +f; command calc \"\$@\"; }\n")
            append(
                "alias() {\n" +
                    "  if [ -n \"\$HOMETTY_LOADING\" ]; then command alias \"\$@\"; return; fi\n" +
                    "  if [ \"\$#\" -eq 0 ]; then hometty alias; command alias; return; fi\n" +
                    "  case \"\$*\" in\n" +
                    // Forget remembered command paths, so a new alias takes over at once.
                    "    *=*) hometty alias \"\$@\" && hash -r ;;\n" +
                    "    *) hometty alias \"\$@\" 2>/dev/null || command alias \"\$@\" ;;\n" +
                    "  esac\n" +
                    "}\n"
            )
            // Shell aliases (from .shrc) go quietly; saved ones are the launcher's to remove.
            append(
                "unalias() {\n" +
                    "  if [ -n \"\$HOMETTY_LOADING\" ]; then command unalias \"\$@\"; return; fi\n" +
                    "  hash -r\n" +
                    "  if command unalias \"\$@\" 2>/dev/null; then hometty unalias \"\$@\" 2>/dev/null; return 0; fi\n" +
                    "  hometty unalias \"\$@\"\n" +
                    "}\n"
            )
            if (prefs[Settings.showHints])
                append(
                    "case \"\$-\" in *i*) printf 'hometty $version\\napps: list   config: settings   help\\n\\n';; esac\n"
                )
            append(
                "HOMETTY_LOADING=1; [ ! -f \"\$HOMETTY_DATA/.shrc\" ] || . \"\$HOMETTY_DATA/.shrc\"; unset HOMETTY_LOADING\n"
            )
            // A PS1 from .shrc keeps the prompt marks the terminal finds the prompt by.
            val start = ShellMarks.PROMPT
            val end = ShellMarks.INPUT
            append(
                "case \"\$PS1\" in *${Shell.quote(start)}*) ;; " +
                    "*) PS1=${Shell.quote("\\[$start\\]")}\"\$PS1\"${Shell.quote("\\[$end\\]")} ;; esac\n"
            )
        }
}
