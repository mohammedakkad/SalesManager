package com.trader.salesmanager

import android.app.Application
import android.content.Context
import android.print.PrintManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers.ClassParameter.from
import org.robolectric.util.ReflectionHelpers.callInstanceMethod
import org.robolectric.util.ReflectionHelpers.getField

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 33], application = Application::class)
class PrintingFromThePagesTest {
    /** Android stops an application that prints with anything else ("Can print only from an activity"). */
    @Test fun thePrinterIsAskedByThePageItself() {
        val activity = MainActivity()
        // As Android's ActivityThread does it. Robolectric would attach the context of the application.
        val application = ApplicationProvider.getApplicationContext<Application>()
        val system = application.createConfigurationContext(application.resources.configuration)
        callInstanceMethod<Unit>(system, "setOuterContext", from(Context::class.java, activity))
        callInstanceMethod<Unit>(activity, "attachBaseContext", from(Context::class.java, system))

        val printing = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
        assertSame(activity, getField<Context>(printing, "mContext"))
        // The pages stay Arabic, whatever the language of the phone is.
        assertEquals("ar", activity.resources.configuration.locales[0].language)
    }
}
