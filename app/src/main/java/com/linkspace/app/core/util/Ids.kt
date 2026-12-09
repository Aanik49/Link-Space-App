package com.linkspace.app.core.util

import java.util.UUID

/** Stable record identifier. Safe to generate offline and to sync later. */
fun newId(): String = UUID.randomUUID().toString()

fun nowMillis(): Long = System.currentTimeMillis()
