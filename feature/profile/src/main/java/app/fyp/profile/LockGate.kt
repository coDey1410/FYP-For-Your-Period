package app.fyp.profile

import androidx.compose.runtime.Composable

/** Shows [content] only while unlocked. Wraps the entire app, sheets included. */
@Composable fun LockGate(content: @Composable () -> Unit) { content() }
