package app.fyp

import android.app.Application

/** Nothing starts here on purpose: the database opens on first use, off the main thread. */
class FypApp : Application()
