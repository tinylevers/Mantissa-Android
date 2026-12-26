package dev.kosuke.mantissa.accessibility

import android.content.res.Resources
import androidx.annotation.StringRes

/**
 * Abstraction over Android [Resources.getString] so accessibility speech builders stay pure,
 * load all English and Japanese copy from string resources, and remain testable on the JVM.
 */
fun interface SpeechResources {
    fun get(@StringRes id: Int, vararg args: Any): String
}

class AndroidSpeechResources(private val resources: Resources) : SpeechResources {
    override fun get(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)
}
