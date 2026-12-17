package com.basharat.neet

import android.appwidget.AppWidgetHostView
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.ThemeMode
import com.basharat.neet.widget.TodayWidgetReceiver
import com.basharat.neet.widget.WidgetList
import com.basharat.neet.widget.WidgetLook
import com.basharat.neet.widget.WidgetModel
import com.basharat.neet.widget.WidgetRenderer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v0.26.2: the list's setRemoteAdapter and setPendingIntentTemplate live on the ROOT RemoteViews (one per size),
 * never inside the nested RemoteViews Glance's AndroidRemoteViews adds (that failed on ColorOS 15: blank list).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V262WidgetRootAdapterTest {
    private val ctx: android.content.Context get() = ApplicationProvider.getApplicationContext()

    private fun task(id: Long, done: Boolean = false, parent: Long? = null) =
        TaskEntity(id = id, title = "t$id", dueEpochDay = 0L, completedAt = if (done) 1L else null, createdAt = 0L, orderKey = id.toDouble(), parentId = parent)

    private val tasks = (1L..12L).map { task(it) } + task(50) + (51L..54L).map { task(it, parent = 50) } + task(90, done = true)

    private fun render(sizes: List<DpSize>, badge: Boolean = true, gen: Int = 0): RemoteViews = runBlocking {
        WidgetRenderer.composeViews(
            context = ctx,
            glanceId = Class.forName("androidx.glance.appwidget.AppWidgetId").getConstructor(Int::class.javaPrimitiveType).newInstance(7) as androidx.glance.GlanceId,
            options = Bundle(),
            sizes = sizes,
            tasks = tasks,
            look = WidgetLook(ThemeMode.System, Color(0xFF5856D6), Color(0xFF5E5CE6), badge = badge),
            held = emptyMap(),
            gen = gen,
            appWidgetId = 7,
            provider = ComponentName(ctx, TodayWidgetReceiver::class.java),
        )
    }

    private fun field(o: Any, name: String): Any? {
        var c: Class<*>? = o.javaClass
        while (c != null) {
            runCatching { return c.getDeclaredField(name).also { it.isAccessible = true }.get(o) }
            c = c.superclass
        }
        return null
    }

    @Suppress("UNCHECKED_CAST")
    private fun actions(rv: RemoteViews): List<Any> = (field(rv, "mActions") as? List<Any>).orEmpty()

    /** The per-size top-level RemoteViews (a size map's entries, or the RemoteViews itself). */
    @Suppress("UNCHECKED_CAST")
    private fun roots(rv: RemoteViews): List<RemoteViews> {
        val sized = field(rv, "mSizedRemoteViews") as? List<RemoteViews>
        if (!sized.isNullOrEmpty()) return sized
        val land = field(rv, "mLandscape") as? RemoteViews
        val port = field(rv, "mPortrait") as? RemoteViews
        return if (land != null && port != null) listOf(land, port) else listOf(rv)
    }

    /** Every RemoteViews nested under [rv] through addView actions (not [rv] itself). */
    private fun nested(rv: RemoteViews): List<RemoteViews> {
        val out = ArrayList<RemoteViews>()
        fun go(r: RemoteViews) {
            for (a in actions(r)) {
                val child = field(a, "mNestedViews") as? RemoteViews ?: continue
                out += child
                go(child)
            }
        }
        go(rv)
        return out
    }

    private fun isAdapter(a: Any) = a.javaClass.simpleName.let { it.contains("RemoteCollectionItemListAdapter") || it.contains("SetRemoteViewsAdapterIntent") || it.contains("RemoteViewsAdapter") }
    private fun isTemplate(a: Any) = a.javaClass.simpleName.contains("SetPendingIntentTemplate")
    private fun viewId(a: Any): Int = field(a, "mViewId") as Int

    private fun assertOnRoot(rv: RemoteViews, listId: Int) {
        val rs = roots(rv)
        assertTrue(rs.isNotEmpty())
        for (root in rs) {
            val top = actions(root)
            assertEquals("root has the list adapter", 1, top.count { isAdapter(it) && viewId(it) == listId })
            assertEquals("root has the click template", 1, top.count { isTemplate(it) && viewId(it) == listId })
            // ...after the addView that puts the ListView in (actions run in order).
            val adds = top.indices.filter { field(top[it], "mNestedViews") != null }
            assertTrue(adds.isNotEmpty())
            assertTrue(top.indexOfFirst { isAdapter(it) } > adds.min())
            for (n in nested(root)) {
                assertTrue("no adapter in a nested RemoteViews", actions(n).none { isAdapter(it) })
                assertTrue("no template in a nested RemoteViews", actions(n).none { isTemplate(it) })
            }
            // The list itself is still in a nested RemoteViews (placement unchanged).
            assertTrue(nested(root).any { it.layoutId == R.layout.widget_list_a || it.layoutId == R.layout.widget_list_b })
        }
    }

    @Test fun adapterAndTemplateAreOnTheRoot() = assertOnRoot(render(listOf(DpSize(300.dp, 320.dp))), R.id.widget_list_a)

    @Test fun oddGenerationUsesListBOnTheRoot() = assertOnRoot(render(listOf(DpSize(300.dp, 320.dp)), gen = 1), R.id.widget_list_b)

    @Test fun everySizeOfASizeMapHasItsOwnRootAdapter() {
        val rv = render(listOf(DpSize(180.dp, 140.dp), DpSize(300.dp, 320.dp)), badge = false)
        assertEquals("one root per size", 2, roots(rv).size)
        assertOnRoot(rv, R.id.widget_list_a)
    }

    @Test fun emptyDayHasNoList() {
        val rv = runBlocking {
            WidgetRenderer.composeViews(
                ctx, Class.forName("androidx.glance.appwidget.AppWidgetId").getConstructor(Int::class.javaPrimitiveType).newInstance(7) as androidx.glance.GlanceId,
                Bundle(), listOf(DpSize(300.dp, 320.dp)), emptyList(), WidgetLook.Default, emptyMap(), 0, 7, ComponentName(ctx, TodayWidgetReceiver::class.java),
            )
        }
        assertTrue(actions(rv).none { isAdapter(it) || isTemplate(it) })
    }

    private fun findList(v: View, id: Int): ListView? {
        if (v.id == id && v is ListView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findList(v.getChildAt(i), id)?.let { return it }
        return null
    }

    /**
     * Inflates [rv] the way a launcher's AppWidgetHostView does (its own apply / applyAsync with the host as the parent;
     * Robolectric's shadow of updateAppWidget skips that, so it is called directly): synchronously, or asynchronously
     * like launchers that call AppWidgetHostView.setExecutor (e.g. ColorOS). Returns the ListView, or null.
     */
    private fun inflate(rv: RemoteViews, async: Boolean, listId: Int = R.id.widget_list_a): ListView? {
        val host = AppWidgetHostView(ctx)
        val view: View = if (!async) {
            rv.apply(ctx, host)
        } else {
            var out: View? = null
            var err: Exception? = null
            // RemoteViews.applyAsync and OnViewAppliedListener are hidden: reach them by reflection.
            val listenerCls = Class.forName("android.widget.RemoteViews\$OnViewAppliedListener")
            val listener = java.lang.reflect.Proxy.newProxyInstance(listenerCls.classLoader, arrayOf(listenerCls)) { _, m, args ->
                when (m.name) {
                    "onViewApplied" -> out = args[0] as View
                    "onError" -> err = args[0] as Exception
                }
                null
            }
            RemoteViews::class.java.getMethod(
                "applyAsync", android.content.Context::class.java, ViewGroup::class.java, java.util.concurrent.Executor::class.java, listenerCls,
            ).invoke(rv, ctx, host, java.util.concurrent.Executor { it.run() }, listener)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            err?.let { throw it }
            out ?: error("async apply did not finish")
        }
        host.addView(view)
        return findList(view, listId)
    }

    private fun inflatesWithEveryRow(sizes: List<DpSize>, badge: Boolean, async: Boolean) {
        val rv = render(sizes, badge)
        val rows = WidgetModel.from(tasks).rows.size
        for (root in roots(rv) + rv) {
            val list = inflate(root, async)
            assertNotNull("the host inflated the ListView", list)
            assertNotNull("the ListView has its adapter", list!!.adapter)
            assertEquals("adapter has every row", rows, list.adapter.count)
        }
    }

    @Test fun hostViewInflatesTheListWithEveryRow() = inflatesWithEveryRow(listOf(DpSize(300.dp, 320.dp)), badge = true, async = false)

    @Test fun asyncHostViewInflatesTheListWithEveryRow() = inflatesWithEveryRow(listOf(DpSize(300.dp, 320.dp)), badge = true, async = true)

    @Test fun hostViewInflatesEverySizeWithEveryRow() = inflatesWithEveryRow(listOf(DpSize(180.dp, 140.dp), DpSize(300.dp, 320.dp)), badge = false, async = false)

    @Test fun asyncHostViewInflatesEverySizeWithEveryRow() = inflatesWithEveryRow(listOf(DpSize(180.dp, 140.dp), DpSize(300.dp, 320.dp)), badge = false, async = true)

    /** Control: the v0.26.1 shape (adapter on the nested RemoteViews) gets no adapter when a host inflates asynchronously. */
    @Test fun nestedAdapterFailsOnAnAsyncHost() {
        val model = WidgetModel.from(tasks)
        val ink = com.basharat.neet.widget.WidgetInk.of(WidgetLook.Default)
        val nestedList = WidgetList.views(ctx, 7, model, ink, false, 0)
        WidgetList.attach(nestedList, ctx, 7, model, ink, false, 0)
        val outer = RemoteViews(ctx.packageName, R.layout.widget_fallback)
        outer.addView(R.id.widget_fallback_root, nestedList)
        val list = inflate(outer, async = true)
        assertNotNull(list)
        assertEquals("nested setRemoteAdapter is dropped on an async host (the ColorOS blank list)", null, list!!.adapter)
        // The same list with its adapter on the root works.
        val fixed = RemoteViews(ctx.packageName, R.layout.widget_fallback)
        fixed.addView(R.id.widget_fallback_root, WidgetList.views(ctx, 7, model, ink, false, 0))
        WidgetList.attach(fixed, ctx, 7, model, ink, false, 0)
        assertEquals(model.rows.size, inflate(fixed, async = true)!!.adapter.count)
    }

    @Test fun listViewsCarryNoAdapterThemselves() {
        val model = WidgetModel.from(tasks)
        val v = WidgetList.views(ctx, 7, model, com.basharat.neet.widget.WidgetInk.of(WidgetLook.Default), small = false, gen = 0)
        assertTrue(actions(v).none { isAdapter(it) || isTemplate(it) })
    }
}
