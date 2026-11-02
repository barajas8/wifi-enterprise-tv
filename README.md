# WiFi Enterprise TV

Pequeña app de código abierto para conectar **Android TV** (TV boxes, Xiaomi Mi Box, televisores con Android TV…) a redes **WPA/WPA2-Enterprise (802.1X)**, como las que usan un servidor **FreeRADIUS**, redes de empresa o eduroam.

Muchos dispositivos Android TV pueden conectarse a estas redes (el sistema lo soporta), pero sus ajustes simplificados no muestran los campos necesarios: método EAP, fase 2, identidad… Esta app crea la red usando la API de Android y se conecta.

## Funciones

- Métodos EAP: **PEAP** y **TTLS**.
- Fase 2: **MSCHAPv2**, **PAP**, **GTC** o ninguna.
- Identidad anónima opcional.
- Interfaz pensada para el mando a distancia.
- Registro en pantalla del proceso: estado del supplicant, errores de autenticación y conexión.
- Recuerda la red, el usuario y los métodos para la próxima vez. **La contraseña nunca se guarda en la app**; solo la almacena Android dentro de la configuración de la red.
- Sin internet, sin anuncios, sin rastreo. Ninguna dependencia externa.

## Compatibilidad

| Android | Estado |
|---|---|
| 5.0 – 9 (API 21–28) | Debería funcionar. Diseñada para Xiaomi Mi Box S (Android TV 9). Se agradecen informes de prueba en otros modelos. |
| 10 (API 29) | Probablemente funcione, porque la app apunta a `targetSdk 28`. |
| 11 o superior | Puede que el sistema rechace redes sin certificado CA validado. |

> La app **no valida el certificado del servidor** (equivale a "No validar" en los ajustes de Android). Es cómodo en una red doméstica propia, pero en redes ajenas un atacante podría suplantar el punto de acceso y capturar tus credenciales. Úsala en redes de confianza.

## Instalación

1. Descarga el APK desde la sección **Releases**.
2. En la TV, activa los **orígenes desconocidos** para la app con la que vayas a instalar: *Ajustes → Preferencias del dispositivo → Seguridad y restricciones*.
3. Pasa el APK a la TV de alguna de estas formas:
   - Con *Send Files to TV*.
   - Con un pendrive.
   - Con ADB: `adb install WiFiEnterpriseTV.apk`.

   Si la TV todavía no tiene red, puedes conectarla un momento al punto de acceso del móvil.
4. Si ya existe en la TV una red con el mismo nombre creada desde Ajustes, **olvídala** primero.
5. Abre **WiFi Enterprise**, rellena los datos y pulsa **CONECTAR**.

## Configuración habitual con FreeRADIUS

| Campo | Valor |
|---|---|
| Método EAP | PEAP |
| Fase 2 | MSCHAPV2 |
| Usuario / contraseña | los definidos en FreeRADIUS (`users`, SQL, LDAP…) |

Para diagnosticar problemas, lanza el servidor en modo depuración mientras pruebas:

```bash
sudo systemctl stop freeradius
sudo freeradius -X
```

- **No llega nada al servidor:** la TV no está intentando EAP. Revisa el SSID y el router.
- **Llega y se rechaza:** el log indica el motivo (método EAP, contraseña, versión de TLS…).

## Compilar

### Con Android Studio o Gradle

Abre el proyecto en Android Studio, o ejecuta:

```bash
gradle assembleRelease
```

### Solo con las herramientas del SDK (sin Gradle)

Necesitas JDK, el SDK con `platforms;android-28` y `build-tools`:

```bash
ANDROID_HOME=/ruta/al/sdk ./scripts/build-sdk.sh
# o, firmando con tu propia clave:
ANDROID_HOME=/ruta/al/sdk KEYSTORE=mi-clave.jks KEY_ALIAS=release ./scripts/build-sdk.sh
```

### ¿Por qué `targetSdk 28`?

A partir de `targetSdk 29`, Android ignora `WifiManager.addNetwork()` en apps normales y obliga a usar *network suggestions*, que no dejan forzar la conexión. Mantener 28 permite que la app funcione como se espera en Android TV. Por esta misma razón no es apta para Google Play.

## Contribuir

Se aceptan issues y pull requests. Ideas pendientes:

- Validación de certificado CA y dominio.
- EAP-TLS con certificado de cliente.
- Escaneo de redes cercanas.
- Traducciones.

## Licencia

[MIT](LICENSE)
