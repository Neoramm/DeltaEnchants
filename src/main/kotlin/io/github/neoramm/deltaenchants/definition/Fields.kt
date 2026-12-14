package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import io.github.neoramm.triggerengine.core.config.impl.ParseErrors
import java.util.*

class Fields(val node: ConfigNode, val diagnostics: Diagnostics) {

  var valid = true
    private set

  fun keys(allowed: List<String>, owner: String) {
    for (key in node.keys()) {
      if (key.lowercase(Locale.ROOT) !in allowed) {
        fail(node.get(key), "'$key' is not a valid key for $owner", Suggestions.hintOrList(key, allowed))
      }
    }
  }

  fun present(key: String): Boolean = node.get(key)?.let { it.kind() != NodeKind.EMPTY } ?: false

  fun child(key: String): ConfigNode? = node.get(key)?.takeIf { it.kind() != NodeKind.EMPTY }

  fun string(key: String, default: String): String {
    val value = child(key) ?: return default
    if (!value.isScalar) {
      fail(value, "'$key' must be text, but found ${ParseErrors.describe(value)}")
      return default
    }
    return value.text() ?: default
  }

  fun int(key: String, default: Int, range: IntRange): Int {
    val value = child(key) ?: return default
    val parsed = if (value.isScalar) value.text()?.trim()?.toIntOrNull() else null
    if (parsed == null || parsed !in range) {
      fail(
        value,
        "'$key' must be an integer between ${range.first} and ${range.last}, but found ${ParseErrors.describe(value)}"
      )
      return default
    }
    return parsed
  }

  fun bool(key: String, default: Boolean): Boolean {
    val value = child(key) ?: return default
    return when (if (value.isScalar) value.text()?.trim()?.lowercase(Locale.ROOT) else null) {
      "true", "yes" -> true
      "false", "no" -> false
      else -> {
        fail(value, "'$key' must be true or false, but found ${ParseErrors.describe(value)}")
        default
      }
    }
  }

  fun chance(key: String, default: Double): Double {
    val value = child(key) ?: return default
    val raw = if (value.isScalar) value.text()?.trim()?.lowercase(Locale.ROOT) else null
    val parsed = when (raw) {
      "true", "yes" -> 100.0
      "false", "no" -> 0.0
      null -> null
      else -> raw.removeSuffix("%").trim().toDoubleOrNull()
    }
    if (parsed == null || parsed < 0 || parsed > 100) {
      fail(value, "'$key' must be true, false or a chance like 50%, but found ${ParseErrors.describe(value)}")
      return default
    }
    return parsed
  }

  fun rate(key: String): Rate? {
    val value = child(key) ?: return null
    val raw = if (value.isScalar) value.text()?.trim()?.removeSuffix("%") else null
    val parts = raw?.split('-')?.map { it.trim().removeSuffix("%").toIntOrNull() }
    val rate = when {
      parts == null || parts.any { it == null } -> null
      parts.size == 1 -> Rate(parts[0]!!, parts[0]!!)
      parts.size == 2 -> Rate(parts[0]!!, parts[1]!!)
      else -> null
    }
    if (rate == null || rate.min !in 0..100 || rate.max !in 0..100 || rate.min > rate.max) {
      fail(
        value,
        "'$key' must be a percentage from 0 to 100 or a range like 60-100, but found ${ParseErrors.describe(value)}"
      )
      return null
    }
    return rate
  }

  fun range(key: String, min: Int, max: Int): Rate? {
    val value = child(key) ?: return null
    val raw = if (value.isScalar) value.text()?.trim() else null
    val parts = raw?.split(Regex("(?<=\\d)-"))?.map { it.trim().toIntOrNull() }
    val rate = when {
      parts == null || parts.any { it == null } -> null
      parts.size == 1 -> Rate(parts[0]!!, parts[0]!!)
      parts.size == 2 -> Rate(parts[0]!!, parts[1]!!)
      else -> null
    }
    if (rate == null || rate.min !in min..max || rate.max !in min..max || rate.min > rate.max) {
      fail(
        value,
        "'$key' must be a number from $min to $max or a range like 5-15, but found ${ParseErrors.describe(value)}"
      )
      return null
    }
    return rate
  }

  fun double(key: String, default: Double, min: Double, max: Double): Double {
    val value = child(key) ?: return default
    val parsed = if (value.isScalar) value.text()?.trim()?.toDoubleOrNull() else null
    if (parsed == null || parsed < min || parsed > max) {
      fail(
        value,
        "'$key' must be a number between ${number(min)} and ${number(max)}, but found ${ParseErrors.describe(value)}"
      )
      return default
    }
    return parsed
  }

  private fun number(value: Double): String =
    if (value == Math.floor(value)) value.toLong().toString() else value.toString()

  fun strings(key: String): List<String>? {
    val value = child(key) ?: return null
    if (value.isScalar) {
      return listOf(value.text().orEmpty().trim())
    }
    if (!value.isList) {
      fail(value, "'$key' must be a list, but found ${ParseErrors.describe(value)}")
      return null
    }
    val result = ArrayList<String>()
    for (element in value.elements()) {
      if (element.isScalar) {
        result += element.text().orEmpty().trim()
      } else {
        fail(element, "each element of '$key' must be text, but found ${ParseErrors.describe(element)}")
      }
    }
    return result
  }

  fun <T> choice(key: String, default: T, options: List<String>, find: (String) -> T?): T {
    val raw = child(key)?.takeIf { it.isScalar }?.text()?.trim()?.lowercase(Locale.ROOT) ?: return default
    return find(raw) ?: run {
      fail(node.get(key), "'$raw' is not a valid value for '$key'", Suggestions.hintOrList(raw, options))
      default
    }
  }

  fun cost(key: String, default: EnchantCost): EnchantCost {
    val value = child(key) ?: return default
    if (!value.isMap) {
      fail(value, "'$key' must have base and per-level, e.g. {base: 10, per-level: 8}")
      return default
    }
    val fields = Fields(value, diagnostics)
    fields.keys(listOf("base", "per-level"), "'$key'")
    val cost =
      EnchantCost(fields.int("base", default.base, 0..1000), fields.int("per-level", default.perLevel, 0..1000))
    if (!fields.valid) {
      valid = false
    }
    return cost
  }

  fun invalidate() {
    valid = false
  }

  fun fail(at: ConfigNode?, message: String, hint: String? = null) {
    diagnostics.error((at ?: node).position(), message, hint)
    valid = false
  }

  fun warn(at: ConfigNode?, message: String) {
    diagnostics.warning((at ?: node).position(), message)
  }
}
