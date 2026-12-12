package org.centerpointvfd.atak.signals

import android.content.Context
import android.graphics.drawable.Drawable
import com.atak.plugins.impl.PluginContextProvider
import com.atakmap.android.maps.MapView
import gov.tak.api.commons.graphics.Bitmap
import gov.tak.api.plugin.IPlugin
import gov.tak.api.plugin.IServiceController
import gov.tak.api.ui.IHostUIService
import gov.tak.api.ui.Pane
import gov.tak.api.ui.PaneBuilder
import gov.tak.api.ui.ToolbarItem
import gov.tak.api.ui.ToolbarItemAdapter
import gov.tak.platform.marshal.MarshalManager
import org.centerpointvfd.atak.signals.atak.SignalsCotBridge
import org.centerpointvfd.atak.signals.atak.TenderMarkerManager
import org.centerpointvfd.atak.signals.model.TenderTrackerStore
import org.centerpointvfd.atak.signals.ui.SignalsPaneController
import org.centerpointvfd.atak.signals.ui.TenderProfilePrefs

/**
 * Main ATAK plugin entry point registered in assets/plugin.xml.
 */
class SignalsPlugin(
    serviceController: IServiceController
) : IPlugin {

    private val pluginContext: Context? = serviceController
        .getService(PluginContextProvider::class.java)
        ?.pluginContext

    private val uiService: IHostUIService? = serviceController
        .getService(IHostUIService::class.java)

    private val toolbarItem: ToolbarItem?

    private var store: TenderTrackerStore? = null
    private var cotBridge: SignalsCotBridge? = null
    private var markerManager: TenderMarkerManager? = null
    private var paneController: SignalsPaneController? = null
    private var pane: Pane? = null

    init {
        if (pluginContext != null) {
            pluginContext.setTheme(R.style.ATAKPluginTheme)
            val iconDrawable: Drawable = pluginContext.resources.getDrawable(R.drawable.ic_launcher, pluginContext.theme)
            toolbarItem = ToolbarItem.Builder(
                pluginContext.getString(R.string.app_name),
                MarshalManager.marshal(
                    iconDrawable,
                    Drawable::class.java,
                    Bitmap::class.java
                )
            )
                .setListener(object : ToolbarItemAdapter() {
                    override fun onClick(item: ToolbarItem?) {
                        togglePane()
                    }
                })
                .setIdentifier(pluginContext.packageName)
                .build()
        } else {
            toolbarItem = null
        }
    }

    override fun onStart() {
        if (uiService != null && toolbarItem != null) {
            uiService.addToolbarItem(toolbarItem)
        }
        val mapView = MapView.getMapView() ?: return
        val ctx = pluginContext ?: return

        val trackerStore = TenderTrackerStore()
        val bridge = SignalsCotBridge(trackerStore)
        val markers = TenderMarkerManager(mapView)
        val prefs = TenderProfilePrefs(mapView.context)
        val controller = SignalsPaneController(
            pluginContext = ctx,
            atakContext = mapView.context,
            mapView = mapView,
            store = trackerStore,
            cotBridge = bridge,
            markerManager = markers,
            prefs = prefs
        )

        store = trackerStore
        cotBridge = bridge
        markerManager = markers
        paneController = controller

        bridge.register()
        controller.start()
    }

    override fun onStop() {
        if (uiService != null) {
            val currentPane = pane
            if (currentPane != null && uiService.isPaneVisible(currentPane)) {
                uiService.closePane(currentPane)
            }
            if (toolbarItem != null) {
                uiService.removeToolbarItem(toolbarItem)
            }
        }
        paneController?.dispose()
        cotBridge?.unregister()
        markerManager?.dispose()
        store?.clear()

        pane = null
        paneController = null
        cotBridge = null
        markerManager = null
        store = null
    }

    private fun togglePane() {
        val ui = uiService ?: return
        val controller = paneController ?: return

        val currentPane = pane
        if (currentPane != null && ui.isPaneVisible(currentPane)) {
            ui.closePane(currentPane)
            return
        }

        val targetPane = currentPane ?: PaneBuilder(controller.rootView)
            .setMetaValue(Pane.RELATIVE_LOCATION, Pane.Location.Default)
            .setMetaValue(Pane.PREFERRED_WIDTH_RATIO, 0.5)
            .setMetaValue(Pane.PREFERRED_HEIGHT_RATIO, 0.75)
            .build()
            .also { pane = it }

        ui.showPane(targetPane, object : IHostUIService.IPaneLifecycleListener {
            override fun onPaneVisible(visible: Boolean) {
                if (visible) {
                    controller.onPaneShown()
                }
            }

            override fun onPaneClose() {
            }
        })
    }
}
