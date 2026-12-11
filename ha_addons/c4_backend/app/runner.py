import json
import logging
import os
from pathlib import Path
from urllib.request import Request, urlopen

import uvicorn

from .main import create_app
from .mcp_api import validate_mcp_options
from .mqtt import MqttWorker
from .ha_integration import InstallConflict, IntegrationDiscovery, Workers, install_bundle


def load_options():
    path = Path(os.environ.get("C4_OPTIONS_FILE", "/data/options.json"))
    options = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
    if "C4_API_TOKEN" in os.environ:
        options["api_token"] = os.environ["C4_API_TOKEN"]
    token = options.get("api_token", "")
    if not isinstance(token, str) or token.strip() != token or (token != "test" and len(token) < 32):
        raise ValueError("Set api_token to a private random token of at least 32 characters, or 'test' for trials")
    options.setdefault("mqtt_enabled", False)
    if not isinstance(options["mqtt_enabled"], bool):
        raise ValueError("mqtt_enabled must be a boolean")
    options.setdefault("install_integration", True)
    if not isinstance(options["install_integration"], bool):
        raise ValueError("install_integration must be a boolean")
    options.setdefault('mcp_token', '')
    options.setdefault('mcp_account_id', '')
    if options['mcp_account_id'] == 'legacy':
        options.update(mcp_token='', mcp_account_id='')
        logging.warning('Retired unowned MCP configuration disabled; select a paired account in CANorama')
    validate_mcp_options(options['mcp_token'], options['mcp_account_id'], token)
    return options


def supervisor_mqtt(base_url="http://supervisor"):
    token = os.environ.get("SUPERVISOR_TOKEN")
    if not token:
        raise ValueError("MQTT auto discovery requires Supervisor")
    request = Request(base_url + "/services/mqtt", headers={"Authorization": "Bearer " + token})
    with urlopen(request, timeout=5) as response:
        result = json.load(response)
    if result.get("result") != "ok":
        raise ValueError("Supervisor MQTT service not available")
    data = result["data"]
    return {"host": data["host"], "port": data["port"],
            "username": data["username"], "password": data["password"], "tls": data.get("ssl", False)}


def main():
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s: %(message)s")
    options = load_options()
    data_dir = os.environ.get("C4_DATA_DIR", "/data")
    workers = [MqttWorker(resolver=supervisor_mqtt)] if options["mqtt_enabled"] else []
    ha_config = Path(os.environ.get("C4_HA_CONFIG_DIR", "/homeassistant"))
    if options["install_integration"] and ha_config.is_dir():
        try:
            bundle = Path(__file__).parents[1] / "integration/c4_vts"
            if install_bundle(bundle, ha_config, data_dir):
                logging.info("C4 integration installed/updated; restart Home Assistant to load it")
            if os.environ.get("SUPERVISOR_TOKEN"):
                workers.append(IntegrationDiscovery())
        except (InstallConflict, OSError, ValueError) as error:
            logging.error("C4 integration installation stopped: %s", error)
    app = create_app(data_dir, options["api_token"], Workers(workers),
                     mcp_token=options['mcp_token'], mcp_account_id=options['mcp_account_id'])
    # Forwarded headers are not trusted. Public HTTPS is handled by Home Assistant.
    uvicorn.run(app, host=os.environ.get("C4_HOST", "0.0.0.0"), port=int(os.environ.get("C4_PORT", "8099")),
                proxy_headers=False, access_log=False)


if __name__ == "__main__":
    main()
