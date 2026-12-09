"""C4 add-on HTTPS endpoint on Home Assistant's existing listener."""
from aiohttp import web
from homeassistant.components.http import HomeAssistantView
from homeassistant.helpers.aiohttp_client import async_get_clientsession

from .bridge import MAX_BODY, MAX_BACKUP_BODY, MAX_FAVORITE_OPERATION, DashboardBackupBridge, FavoriteAddressesBridge, TripBridge

DOMAIN = "c4_vts"


async def async_setup(hass, config):
    hass.data[DOMAIN] = {"bridge": None}
    hass.http.register_view(C4TripView(hass))
    hass.http.register_view(C4CaptureView(hass))
    hass.http.register_view(C4DbcView(hass))
    hass.http.register_view(C4PairingRequestView(hass))
    hass.http.register_view(C4PairingStatusView(hass))
    hass.http.register_view(C4DashboardBackupView(hass))
    hass.http.register_view(C4FavoriteAddressesView(hass))
    hass.http.register_view(C4FavoriteAddressesSyncView(hass))
    return True


async def async_setup_entry(hass, entry):
    hass.data[DOMAIN]["bridge"] = TripBridge(async_get_clientsession(hass), entry.data["backend_url"])
    hass.data[DOMAIN]["capture_bridge"] = TripBridge(async_get_clientsession(hass), entry.data["backend_url"], "captures")
    hass.data[DOMAIN]["dbc_bridge"] = TripBridge(async_get_clientsession(hass), entry.data["backend_url"], "dbcs")
    hass.data[DOMAIN]["dashboard_backup_bridge"] = DashboardBackupBridge(async_get_clientsession(hass), entry.data["backend_url"])
    hass.data[DOMAIN]["favorite_addresses_bridge"] = FavoriteAddressesBridge(async_get_clientsession(hass), entry.data["backend_url"])
    for collection in ("requests", "status"):
        hass.data[DOMAIN]["pairing_" + collection] = TripBridge(async_get_clientsession(hass), entry.data["backend_url"], "pairing/" + collection)
    entry.async_on_unload(entry.add_update_listener(_reload))
    return True


async def _reload(hass, entry):
    await hass.config_entries.async_reload(entry.entry_id)


async def async_unload_entry(hass, entry):
    hass.data[DOMAIN]["bridge"] = None
    hass.data[DOMAIN]["capture_bridge"] = None
    hass.data[DOMAIN]["dbc_bridge"] = None
    hass.data[DOMAIN]["pairing_requests"] = None
    hass.data[DOMAIN]["pairing_status"] = None
    hass.data[DOMAIN]["dashboard_backup_bridge"] = None
    hass.data[DOMAIN]["favorite_addresses_bridge"] = None
    return True


class C4TripView(HomeAssistantView):
    url = "/api/c4_vts/trips"
    name = "api:c4_vts:trips"
    # This route uses the C4 bearer token, validated by the backend on every POST.
    # A logged-in HA session never bypasses that check.
    requires_auth = False
    max_body_size = MAX_BODY

    def __init__(self, hass):
        self.hass = hass

    async def post(self, request):
        bridge = self.hass.data.get(DOMAIN, {}).get("bridge")
        if bridge is None:
            return web.json_response({"detail": "C4 integration unavailable"}, status=503)
        return await bridge.handle(request)


class C4CaptureView(C4TripView):
    url = "/api/c4_vts/captures"
    name = "api:c4_vts:captures"

    async def post(self, request):
        bridge = self.hass.data.get(DOMAIN, {}).get("capture_bridge")
        if bridge is None:
            return web.json_response({"detail": "C4 integration unavailable"}, status=503)
        return await bridge.handle(request)


class C4DbcView(C4TripView):
    url = "/api/c4_vts/dbcs"
    name = "api:c4_vts:dbcs"

    async def post(self, request):
        bridge = self.hass.data.get(DOMAIN, {}).get("dbc_bridge")
        if bridge is None:
            return web.json_response({"detail": "C4 integration unavailable"}, status=503)
        return await bridge.handle(request)


class C4PairingRequestView(C4TripView):
    url = "/api/c4_vts/pairing/requests"
    name = "api:c4_vts:pairing:requests"
    max_body_size = 8192
    bridge_key = "pairing_requests"

    async def post(self, request):
        bridge = self.hass.data.get(DOMAIN, {}).get(self.bridge_key)
        if bridge is None:
            return web.json_response({"detail": "C4 integration unavailable"}, status=503)
        return await bridge.handle(request)


class C4PairingStatusView(C4PairingRequestView):
    url = "/api/c4_vts/pairing/status"
    name = "api:c4_vts:pairing:status"
    bridge_key = "pairing_status"


class C4DashboardBackupView(C4TripView):
    url = "/api/c4_vts/dashboard-backups"
    extra_urls = ["/api/c4_vts/dashboard-backups/{id}"]
    name = "api:c4_vts:dashboard-backups"
    max_body_size = MAX_BACKUP_BODY

    async def get(self, request, id=None):
        bridge = self.hass.data.get(DOMAIN, {}).get("dashboard_backup_bridge")
        if bridge is None:
            return web.json_response({"detail": "C4 integration unavailable"}, status=503,
                                     headers={"Cache-Control": "no-store"})
        return await bridge.handle(request, id=id)

    async def post(self, request, id=None):
        return await self.get(request, id=id)


class C4FavoriteAddressesView(HomeAssistantView):
    url = '/api/c4_vts/favorite-addresses'
    name = 'api:c4_vts:favorite-addresses'
    requires_auth = False
    max_body_size = 8192

    def __init__(self, hass):
        self.hass = hass

    async def get(self, request):
        bridge = self.hass.data.get(DOMAIN, {}).get('favorite_addresses_bridge')
        if bridge is None:
            return web.json_response({'detail': 'C4 integration unavailable'}, status=503,
                                     headers={'Cache-Control': 'no-store'})
        return await bridge.handle(request)


class C4FavoriteAddressesSyncView(HomeAssistantView):
    url = '/api/c4_vts/favorite-addresses/sync'
    name = 'api:c4_vts:favorite-addresses:sync'
    requires_auth = False
    max_body_size = MAX_FAVORITE_OPERATION

    def __init__(self, hass):
        self.hass = hass

    async def post(self, request):
        bridge = self.hass.data.get(DOMAIN, {}).get('favorite_addresses_bridge')
        if bridge is None:
            return web.json_response({'detail': 'C4 integration unavailable'}, status=503,
                                     headers={'Cache-Control': 'no-store'})
        return await bridge.handle_sync(request)
