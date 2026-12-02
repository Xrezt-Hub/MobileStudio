package com.mobilestudio.app.luau

/**
 * Autocomplete suggestions: keywords, Roblox globals, members of common libraries (after `.`),
 * and identifiers already used in the script. This is a curated list, not the full Roblox API.
 */
object Completions {
    private val MEMBERS: Map<String, List<String>> = mapOf(
        "math" to listOf("abs", "acos", "asin", "atan", "atan2", "ceil", "clamp", "cos", "deg", "exp", "floor", "fmod", "huge", "log", "max", "min", "noise", "pi", "pow", "rad", "random", "randomseed", "round", "sign", "sin", "sqrt", "tan"),
        "string" to listOf("byte", "char", "find", "format", "gmatch", "gsub", "len", "lower", "match", "rep", "reverse", "split", "sub", "upper"),
        "table" to listOf("clear", "clone", "concat", "create", "find", "freeze", "insert", "isfrozen", "move", "pack", "remove", "sort", "unpack"),
        "task" to listOf("cancel", "defer", "delay", "desynchronize", "spawn", "synchronize", "wait"),
        "os" to listOf("clock", "date", "difftime", "time"),
        "coroutine" to listOf("close", "create", "isyieldable", "resume", "running", "status", "wrap", "yield"),
        "Instance" to listOf("new"),
        "Vector3" to listOf("new", "zero", "one", "xAxis", "yAxis", "zAxis"),
        "Vector2" to listOf("new", "zero", "one"),
        "CFrame" to listOf("new", "Angles", "lookAt", "fromEulerAnglesXYZ", "fromAxisAngle", "identity"),
        "Color3" to listOf("new", "fromRGB", "fromHSV", "fromHex"),
        "UDim2" to listOf("new", "fromScale", "fromOffset"),
        "TweenInfo" to listOf("new"),
        "Enum" to listOf("Material", "PartType", "KeyCode", "UserInputType", "EasingStyle", "EasingDirection", "HumanoidStateType"),
    )

    private val SERVICES = listOf(
        "Players", "ReplicatedStorage", "ServerStorage", "ServerScriptService", "Workspace", "Lighting",
        "RunService", "UserInputService", "TweenService", "SoundService", "StarterGui", "StarterPack",
        "StarterPlayer", "DataStoreService", "HttpService", "TeleportService", "CollectionService",
        "ContextActionService", "Debris", "MarketplaceService", "PathfindingService", "TextService",
    )

    private val SNIPPETS = listOf(
        "function", "local function", "for i = 1, 10 do", "for _, v in ipairs(", "for k, v in pairs(",
        "if then", "while true do", "game:GetService(\"", "Instance.new(\"", "task.wait(", "task.spawn(",
        "pcall(function()", "script.Parent", "workspace.", "Players.LocalPlayer",
    )

    /** The identifier characters immediately before [cursor]. */
    fun prefixAt(text: String, cursor: Int): String {
        var i = cursor.coerceIn(0, text.length)
        val end = i
        while (i > 0 && (text[i - 1].isLetterOrDigit() || text[i - 1] == '_')) i--
        return text.substring(i, end)
    }

    fun suggest(text: String, cursor: Int, limit: Int = 8): List<String> {
        val c = cursor.coerceIn(0, text.length)
        val prefix = prefixAt(text, c)
        val before = c - prefix.length

        // Member completion: "<owner>." or "<owner>:" — only for owners we know.
        if (before > 0 && (text[before - 1] == '.' || text[before - 1] == ':')) {
            var j = before - 1
            val ownerEnd = j
            while (j > 0 && (text[j - 1].isLetterOrDigit() || text[j - 1] == '_')) j--
            val owner = text.substring(j, ownerEnd)
            val members = MEMBERS[owner] ?: return emptyList()
            return rank(members, prefix, limit)
        }
        if (prefix.isEmpty()) return emptyList()

        val candidates = LinkedHashSet<String>()
        candidates.addAll(LuauLexer.KEYWORDS)
        candidates.addAll(LuauLexer.BUILTINS)
        candidates.addAll(SERVICES)
        candidates.addAll(SNIPPETS)
        // Words already in the script (skip the one being typed).
        val wordRegex = Regex("[A-Za-z_][A-Za-z0-9_]{2,}")
        for (m in wordRegex.findAll(text)) {
            if (m.range.first == before) continue
            candidates.add(m.value)
        }
        return rank(candidates, prefix, limit)
    }

    private fun rank(items: Collection<String>, prefix: String, limit: Int): List<String> {
        val p = prefix.lowercase()
        return items.asSequence()
            .filter { it.lowercase().startsWith(p) && !(it == prefix) }
            .sortedWith(compareBy({ !it.startsWith(prefix) }, { it.length }, { it }))
            .take(limit)
            .toList()
    }
}
