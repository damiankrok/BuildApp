"""Small same-origin relay for station text files. No device coordinates."""
import re
from threading import Lock
from time import monotonic
from urllib.request import HTTPRedirectHandler, build_opener

STATIONS = frozenset("EPWA EPKK EPGD EPWR EPPO EPKT EPLL EPLB EPRZ EPSC EPBY EPSY EPZG EPRA EPMO".split())
SOURCE = "https://tgftp.nws.noaa.gov/data/observations/metar/stations/"
_cache = {}
_locks = {station: Lock() for station in STATIONS}


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def fetch(station):
    with _locks[station]:
        expiry, data = _cache.get(station, (0, None))
        if monotonic() < expiry:
            return data
        try:
            with build_opener(NoRedirect()).open(SOURCE + station + ".TXT", timeout=6) as upstream:
                data = upstream.read(8193)
                if len(data) > 8192 or station.encode("ascii") not in data:
                    data = None
        except OSError:
            data = None
        _cache[station] = (monotonic() + (240 if data else 30), data)
        return data


def serve_report(handler, path, body):
    match = re.fullmatch(r"/metar/([A-Z]{4})\.TXT", path)
    if not match or match[1] not in STATIONS:
        handler.send_error(404)
        return
    data = fetch(match[1])
    if not data:
        handler.send_error(503)
        return
    handler.send_response(200)
    handler.send_header("Content-Type", "text/plain; charset=ascii")
    handler.send_header("X-Content-Type-Options", "nosniff")
    handler.send_header("Cache-Control", "private, no-store")
    handler.send_header("Content-Length", str(len(data)))
    handler.end_headers()
    if body:
        handler.wfile.write(data)
