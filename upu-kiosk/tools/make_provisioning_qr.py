#!/usr/bin/env python3
"""
upu.io Kiosk — QR kurulum kodu üretici.

Fabrika ayarlarındaki tablette karşılama ekranına 6 kez dokunulup okutulacak QR'ı üretir.
QR okutulunca tablet Kiosk APK'sını indirir, Device Owner yapar; Kiosk da upu.io HMI APK'sını
indirip sessizce kurar.

Örnek:
  python3 make_provisioning_qr.py \
      --kiosk-apk ../app/build/outputs/apk/qa/app-qa.apk \
      --kiosk-url https://dosya.upu.io/kiosk/app-qa.apk \
      --hmi-apk upu-hmi.apk \
      --hmi-url https://dosya.upu.io/hmi/upu-hmi.apk \
      --wifi-ssid KURULUM-AGI --wifi-password '********'

Çıktı: provisioning.json ve (qrcode paketi kuruluysa) provisioning_qr.png
QR görseli için:  pip install "qrcode[pil]"
"""
import argparse
import base64
import hashlib
import json
import sys
from pathlib import Path

ADMIN_COMPONENT = "io.upu.kiosk/.KioskAdminReceiver"
P = "android.app.extra.PROVISIONING_"


def sha256_file(path: Path) -> bytes:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.digest()


def urlsafe_b64(raw: bytes) -> str:
    return base64.urlsafe_b64encode(raw).decode().rstrip("=")


def main() -> int:
    ap = argparse.ArgumentParser(description="upu.io Kiosk QR kurulum kodu üretici")
    ap.add_argument("--kiosk-apk", required=True, type=Path, help="Kiosk APK dosyası (qa veya release)")
    ap.add_argument("--kiosk-url", required=True, help="Kiosk APK'sının HTTPS indirme adresi")
    ap.add_argument("--cert-sha256",
                    help="İmza sertifikasının SHA-256 parmak izi (keytool -list -v çıktısındaki 'SHA256:' satırı). "
                         "Verilirse APK özeti yerine imza özeti kullanılır; QR yeni sürümlerde de geçerli kalır.")
    ap.add_argument("--hmi-apk", type=Path, help="upu.io HMI APK dosyası (SHA-256 hesaplamak için)")
    ap.add_argument("--hmi-url", help="upu.io HMI APK'sının HTTPS indirme adresi")
    ap.add_argument("--wifi-ssid", help="Kurulum sırasında bağlanılacak Wi-Fi")
    ap.add_argument("--wifi-password", help="Wi-Fi şifresi (QR'a düz metin girer!)")
    ap.add_argument("--wifi-security", default="WPA", choices=["WPA", "WEP", "NONE"],
                    help="Wi-Fi güvenlik tipi (varsayılan WPA = WPA/WPA2)")
    ap.add_argument("--wifi-hidden", action="store_true", help="Gizli ağ")
    ap.add_argument("--disable-system-apps", action="store_true",
                    help="Sistem uygulamalarını kapat (tarayıcı vb. tamamen devre dışı). Önce test tabletinde deneyin.")
    ap.add_argument("--out", default="provisioning", help="Çıktı dosya adı öneki")
    a = ap.parse_args()

    if not a.kiosk_url.lower().startswith("https://"):
        sys.exit("HATA: --kiosk-url HTTPS olmalı")
    if not a.kiosk_apk.is_file():
        sys.exit(f"HATA: Kiosk APK bulunamadı: {a.kiosk_apk}")
    if bool(a.hmi_apk) != bool(a.hmi_url):
        sys.exit("HATA: --hmi-apk ve --hmi-url birlikte verilmeli")
    if a.hmi_url and not a.hmi_url.lower().startswith("https://"):
        sys.exit("HATA: --hmi-url HTTPS olmalı")

    data = {
        P + "DEVICE_ADMIN_COMPONENT_NAME": ADMIN_COMPONENT,
        P + "DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": a.kiosk_url,
        P + "SKIP_ENCRYPTION": True,
        P + "LEAVE_ALL_SYSTEM_APPS_ENABLED": not a.disable_system_apps,
        P + "LOCALE": "tr_TR",
        P + "TIME_ZONE": "Europe/Istanbul",
    }

    if a.cert_sha256:
        hex_ = a.cert_sha256.replace(":", "").strip()
        if len(hex_) != 64:
            sys.exit("HATA: --cert-sha256 64 hex karakter olmalı (iki nokta üst üste olabilir)")
        data[P + "DEVICE_ADMIN_SIGNATURE_CHECKSUM"] = urlsafe_b64(bytes.fromhex(hex_))
    else:
        data[P + "DEVICE_ADMIN_PACKAGE_CHECKSUM"] = urlsafe_b64(sha256_file(a.kiosk_apk))

    if a.wifi_ssid:
        data[P + "WIFI_SSID"] = a.wifi_ssid
        data[P + "WIFI_SECURITY_TYPE"] = a.wifi_security
        data[P + "WIFI_HIDDEN"] = a.wifi_hidden
        if a.wifi_password:
            data[P + "WIFI_PASSWORD"] = a.wifi_password

    if a.hmi_apk:
        if not a.hmi_apk.is_file():
            sys.exit(f"HATA: HMI APK bulunamadı: {a.hmi_apk}")
        data[P + "ADMIN_EXTRAS_BUNDLE"] = {
            "upu_hmi_apk_url": a.hmi_url,
            "upu_hmi_apk_sha256": sha256_file(a.hmi_apk).hex(),
        }

    payload = json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    Path(a.out + ".json").write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"✓ {a.out}.json yazıldı ({len(payload)} karakter)")

    try:
        import qrcode  # type: ignore
    except ImportError:
        print("! qrcode paketi yok. QR görseli için:  pip install \"qrcode[pil]\"  ve tekrar çalıştırın.")
        print("  (Alternatif: aşağıdaki tek satırlık JSON'u herhangi bir QR üreticisine yapıştırın.)\n")
        print(payload)
        return 0

    qr = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M, box_size=8, border=4)
    qr.add_data(payload)
    qr.make(fit=True)
    qr.make_image(fill_color="black", back_color="white").save(a.out + "_qr.png")
    print(f"✓ {a.out}_qr.png yazıldı")
    if a.wifi_password:
        print("! UYARI: QR içinde Wi-Fi şifresi düz metin olarak var. QR'ı paylaşmayın, kurulumdan sonra saklayın/imha edin.")
    if not a.cert_sha256:
        print("i Not: APK özeti kullanıldı. Kiosk APK'sı her değiştiğinde QR'ı yeniden üretin "
              "(ya da --cert-sha256 ile imza özeti kullanın).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
