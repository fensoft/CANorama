"""Discover the bundled backend; no Home Assistant admin token is shared."""
from homeassistant.config_entries import ConfigFlow

from . import DOMAIN
from .bridge import backend_url_from_discovery


class C4Flow(ConfigFlow, domain=DOMAIN):
    VERSION = 1

    async def _finish(self, slug, host=None):
        try:
            backend_url = backend_url_from_discovery(slug, host)
        except ValueError:
            return self.async_abort(reason="invalid_discovery")
        await self.async_set_unique_id(DOMAIN)
        self._abort_if_unique_id_configured(updates={"backend_url": backend_url})
        return self.async_create_entry(title="C4 VTS Backend", data={"backend_url": backend_url})

    async def async_step_hassio(self, discovery_info):
        return await self._finish(discovery_info.slug, discovery_info.config.get("host"))

    async def async_step_user(self, user_input=None):
        if user_input is None:
            return self.async_show_form(step_id="user")
        return await self._finish("local_c4_vts_backend")
