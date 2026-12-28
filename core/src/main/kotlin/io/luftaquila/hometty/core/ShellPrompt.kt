package io.luftaquila.hometty.core

/** The OSC 133 marks in the prompt, which the terminal finds prompts and commands by. */
object ShellMarks {
    const val PROMPT = "\u001b]133;A\u0007"
    const val INPUT = "\u001b]133;B\u0007"
    const val COMMAND = "\u001b]133;C\u0007"
}

/** Default foreground in font 1, which the terminal draws in the current input color. */
const val INPUT_COLOR = "\u001b[39;11m"

/** User text goes in variables: PS1 never evaluates settings as shell code. */
object ShellPrompt {
    fun setup(settings: SettingsSnapshot): String {
        val template =
            settings[Settings.prompt]
                .replace("{user}", settings[Settings.username])
                .replace("{device}", settings[Settings.deviceName])
                .filter { it >= ' ' && it != '\u007f' }
        val parts = template.split("{cwd}", limit = 2)
        val prefix = Shell.quote(parts[0])
        val suffix = Shell.quote(parts.getOrElse(1) { "" })
        // OSC 133;A marks the prompt start and 133;B the start of typed input.
        val prompt =
            "\\[${ShellMarks.PROMPT}$INPUT_COLOR\\]\${HOMETTY_PROMPT_PREFIX}" +
                (if (parts.size == 2) "\\w\${HOMETTY_PROMPT_SUFFIX}" else "") +
                " \\[${ShellMarks.INPUT}\\]"
        return "export HOMETTY_SHELL_COLORS=1\nexport HOMETTY_PROMPT_PREFIX=$prefix HOMETTY_PROMPT_SUFFIX=$suffix\nexport PS1=${Shell.quote(prompt)}\n"
    }
}
