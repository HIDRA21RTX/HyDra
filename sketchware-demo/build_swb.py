#!/usr/bin/env python3
"""Genera HyDraTest.swb (copia de seguridad de Sketchware-Pro) con la prueba de hydra-bridge.

Formato (Sketchware-Pro BackupFactory): ZIP con
  project                 JSON cifrado AES/CBC/PKCS5, clave = IV = "sketchwaresecure"
  data/{file,view,logic,library,resource}   cifrados igual
  data/project_config, data/permission, data/local_library   JSON plano
  data/files/java/MainActivity.java         sustituye a la Activity generada
  resources/{fonts,icons,images,sounds}/
"""
import json, sys, time, zipfile
from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

KEY = b"sketchwaresecure"
VERSION = "1.0.11"
LIB = "hydra-bridge-v" + VERSION + "-api26"
LIBDIR = "/storage/emulated/0/.sketchware/libs/local_libs/" + LIB


def enc(text: str) -> bytes:
    p = padding.PKCS7(128).padder()
    data = p.update(text.strip().encode()) + p.finalize()
    e = Cipher(algorithms.AES(KEY), modes.CBC(KEY)).encryptor()
    return e.update(data) + e.finalize()


def lib(t):
    return json.dumps({"appId": "", "adUnits": [], "data": "", "libType": t, "reserved1": "", "reserved2": "",
                       "reserved3": "", "testDevices": [], "useYn": "N", "configurations": {}})


now = time.strftime("%Y%m%d%H%M%S")
project = {
    "custom_icon": False, "sc_ver_code": "1", "my_ws_name": "HyDraTest", "my_app_name": "HyDra Test",
    "sc_ver_name": "1.0", "sc_id": "601", "my_sc_pkg_name": "com.guchidevstudio.hydra.demo", "sketchware_ver": 150,
    "my_sc_reg_dt": now, "color_accent": -16740915.0, "color_primary": -16740915.0,
    "color_primary_dark": -16758849.0, "color_control_highlight": 536870912.0, "color_control_normal": -11677392.0,
}
activity = {"fileName": "main", "fileType": 0, "keyboardSetting": 0, "options": 0, "orientation": 0, "theme": -1}

files = {
    "project": enc(json.dumps(project)),
    "data/file": enc("@activity\n" + json.dumps(activity) + "\n@customview\n"),
    "data/view": enc("@main.xml\n"),
    "data/logic": enc("@MainActivity.java_var\n"),
    "data/library": enc("@firebaseDB\n" + lib(0) + "\n@compat\n" + lib(1) + "\n@admob\n" + lib(2) + "\n@googleMap\n" + lib(3) + "\n"),
    "data/resource": enc("@images\n@sounds\n@fonts\n"),
    "data/project_config": json.dumps({"min_sdk": "26", "target_sdk": "34"}).encode(),
    "data/permission": json.dumps(["android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"]).encode(),
    "data/local_library": json.dumps([{
        "name": LIB, "packageName": "com.guchidevstudio.hydra.bridge",
        "jarPath": LIBDIR + "/classes.jar", "dexPath": LIBDIR + "/classes.dex",
        "manifestPath": LIBDIR + "/AndroidManifest.xml", "pgRulesPath": LIBDIR + "/proguard.txt",
        "assetsPath": LIBDIR + "/assets",
    }]).encode(),
    # Excluded built-in libraries: la librería trae sus propias versiones (Kotlin 2.5,
    # coroutines, okhttp 5.5, okio); las integradas de Sketchware irían antes en el
    # classpath de ejecución y romperían con NoSuchMethodError.
    "data/excluded_library": json.dumps({"first": True, "second": [
        "kotlin-stdlib-2.2.0", "kotlinx-coroutines-core-jvm-1.8.1", "kotlinx-coroutines-android-1.8.1",
        "okhttp-android-5.1.0", "okio-jvm-3.15.0"]}).encode(),
    "data/files/java/MainActivity.java": open(sys.argv[1] if len(sys.argv) > 2 else "files/java/MainActivity.java", "rb").read(),
    "resources/fonts/.nomedia": b"", "resources/images/.nomedia": b"", "resources/sounds/.nomedia": b"",
    "resources/icons/.keep": b"",
}
out = sys.argv[-1] if len(sys.argv) > 1 else "HyDraTest.swb"
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for name, data in files.items():
        z.writestr(name, data)
print(out)
