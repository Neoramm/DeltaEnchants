package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.triggerengine.core.api.ContextKey
import io.github.neoramm.triggerengine.core.api.NumberKey
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.runtime.TriggerContext

class BookHolder(private val id: String, private val keys: EnchantKeys) : TriggerHolder {

  override fun id(): String = id

  override fun bind(ctx: TriggerContext): Boolean = false

  override fun provides(key: ContextKey<*>): Boolean = key === keys.enchant

  override fun provides(key: NumberKey): Boolean = key === keys.level
}
