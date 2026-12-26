"""Local USB-only staging server. Run from the agent venv, never deploy this entry point."""
import datetime as dt
import ipaddress
import os
import re
import ssl
import sys
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

ROOT = Path(__file__).resolve().parent
DATA = ROOT / ".data" / "usb-staging"
CA, CERT, KEY = (DATA / name for name in ("ca.pem", "localhost.pem", "localhost.key"))
PORT = 18443


def prepare_tls():
    DATA.mkdir(parents=True, exist_ok=True)
    if "--renew" not in sys.argv and all(p.exists() for p in (CA, CERT, KEY)):
        return
    now = dt.datetime.now(dt.timezone.utc)
    ca_key = ec.generate_private_key(ec.SECP256R1())
    server_key = ec.generate_private_key(ec.SECP256R1())
    def issue(name, key, root=False):
        builder = (x509.CertificateBuilder()
                   .subject_name(x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, name)]))
                   .issuer_name(x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "3yadty USB Debug")]))
                   .public_key(key.public_key()).serial_number(x509.random_serial_number())
                   .not_valid_before(now - dt.timedelta(minutes=5))
                   .not_valid_after(now + dt.timedelta(days=180))
                   .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()), critical=False)
                   .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(ca_key.public_key()), critical=False)
                   .add_extension(x509.KeyUsage(digital_signature=True, content_commitment=False,
                       key_encipherment=False, data_encipherment=False, key_agreement=False,
                       key_cert_sign=root, crl_sign=root, encipher_only=False, decipher_only=False), critical=True)
                   .add_extension(x509.BasicConstraints(ca=root, path_length=None), critical=True))
        if not root:
            builder = builder.add_extension(x509.SubjectAlternativeName(
                [x509.IPAddress(ipaddress.ip_address("127.0.0.1"))]), critical=False)
        return builder.sign(ca_key, hashes.SHA256()).public_bytes(serialization.Encoding.PEM)
    CA.write_bytes(issue("3yadty USB Debug", ca_key, True))
    CERT.write_bytes(issue("127.0.0.1", server_key))
    KEY.write_bytes(server_key.private_bytes(serialization.Encoding.PEM,
        serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))


def serve():
    import uvicorn
    props = {}
    for line in (ROOT.parent / "mobile" / "staging.properties").read_text(encoding="utf-8-sig").splitlines():
        key, _, value = line.partition("=")
        props[key.strip()] = value.strip()
    url = props.get("supabase.url", "").rstrip("/")
    public = props.get("supabase.publishableKey", "")
    if (not re.fullmatch(r"https://[a-z0-9]{20}\.supabase\.co", url)
            or url == "https://xdgikrkenolebjqwkygq.supabase.co"
            or not re.fullmatch(r"sb_publishable_[A-Za-z0-9_-]+", public)):
        raise SystemExit("Invalid staging configuration")
    os.environ.update(SUPABASE_URL=url, SUPABASE_KEY=public, ALLOW_DEV_AUTH_HEADERS="false")
    sys.path.insert(0, str(ROOT / "src"))
    from agent.config import Settings
    from agent.api.app import create_app
    from agent.db.conversation_store import ConversationRepository
    settings = Settings.from_env(str(ROOT / ".env"))
    settings.require_gemini_api_key()
    if settings.supabase_url != url or settings.supabase_key != public or settings.allow_dev_auth_headers:
        raise SystemExit("Staging settings mismatch")
    repo = ConversationRepository(settings, sqlite_path=DATA / "conversations.db")
    app = create_app(settings=settings, conversation_repository=repo)
    uvicorn.run(app, host="127.0.0.1", port=PORT, ssl_certfile=str(CERT),
                ssl_keyfile=str(KEY), access_log=False, proxy_headers=False)


if __name__ == "__main__":
    prepare_tls()
    if "--check" in sys.argv:
        import json
        import urllib.request
        client = urllib.request.build_opener(urllib.request.ProxyHandler({}),
            urllib.request.HTTPSHandler(context=ssl.create_default_context(cafile=str(CA))))
        with client.open(f"https://127.0.0.1:{PORT}/health", timeout=5) as response:
            result = json.load(response)
            if result["status"] != "ok" or result["dev_auth_enabled"]:
                raise SystemExit("Health check failed")
            print("Staging HTTPS ready; dev auth disabled")
    elif "--prepare" not in sys.argv:
        serve()
