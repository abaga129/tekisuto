package com.abaga129.tekisuto.support

import android.view.View
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import org.hamcrest.Matcher
import org.junit.Rule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Base for tests: every test starts from a freshly reset app and closes what it opened.
 * A failing test leaves a screenshot in [FailureScreenshots.DIR], which the harness script copies to
 * app/build/outputs/test-failures/.
 */
abstract class AppTest {

    @get:Rule(order = Int.MIN_VALUE)
    val appState: TestRule = TestRule { base, description ->
        object : Statement() {
            override fun evaluate() {
                TestApp.reset()
                FailureScreenshots.begin(description)
                try {
                    base.evaluate()
                } catch (failure: Throwable) {
                    // Waits capture the screen when they give up; this covers other failures.
                    FailureScreenshots.capture()
                    throw failure
                } finally {
                    FailureScreenshots.end()
                    TestApp.finishAllActivities()
                }
            }
        }
    }

}

/** Saves one screenshot per failing test, taken as close to the failure as possible. */
object FailureScreenshots {
    /** Written as the shell user, which may use /data/local/tmp. */
    const val DIR = "/data/local/tmp/tekisuto-test-failures"

    private var test: Description? = null
    private var captured = false

    fun begin(description: Description) {
        test = description
        captured = false
    }

    fun end() {
        test = null
    }

    fun capture() {
        val current = test ?: return
        if (captured) return
        captured = true
        runCatching {
            TestApp.shell("mkdir -p $DIR")
            TestApp.shell("screencap -p $DIR/${current.testClass.simpleName}.${current.methodName}.png")
        }
    }
}

/** Clicks the child view [id] inside a list item (for RecyclerViewActions.actionOnItem). */
fun clickChild(id: Int): ViewAction = object : ViewAction {
    override fun getConstraints(): Matcher<View> = isAssignableFrom(View::class.java)
    override fun getDescription() = "click child view $id"
    override fun perform(uiController: UiController, view: View) {
        checkNotNull(view.findViewById<View>(id)) { "No child with id $id" }.performClick()
    }
}
