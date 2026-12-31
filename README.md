# WiFi Enterprise TV

Pequeña app de código abierto para conectar **Android TV** (TV boxes, Xiaomi Mi Box, televisores con Android TV…) a redes **WPA/WPA2-Enterprise (802.1X)**, como las que usan un servidor **FreeRADIUS**, redes de empresa o eduroam.

Muchos dispositivos Android TV pueden conectarse a estas redes (el sistema lo soporta), pero sus ajustes simplificados no muestran los campos necesarios: método EAP, fase 2, identidad… Esta app crea la red usando la API de Android y se conecta.

## Funciones

- Métodos EAP: **PEAP**, **TTLS** y **TLS** (con certificado de usuario `.p12` / `.pfx`).
- Fase 2: **MSCHAPv2**, **MSCHAP**, **PAP**, **GTC** o ninguna, según el método EAP.
- Validación del servidor con **certificado de CA** y **dominio**.
- Búsqueda de redes Enterprise cercanas y soporte de redes ocultas.
- En español e inglés, según el idioma del sistema.
- Identidad anónima opcional.
- Interfaz pensada para el mando a distancia.
- Registro en pantalla del proceso: estado del supplicant, errores de autenticación y conexión. Solo indica «Conectado» si es la red que has pedido.
- Recuerda la red, el usuario y los métodos para la próxima vez. **Las contraseñas y el certificado de usuario nunca se guardan en la app**; solo los almacena Android dentro de la configuración de la red.
- Sin internet, sin anuncios, sin rastreo. Ninguna dependencia externa.

## Compatibilidad

| Android | Estado |
|---|---|
| 5.0 – 9 (API 21–28) | Debería funcionar. Diseñada para Xiaomi Mi Box S (Android TV 9). Se agradecen informes de prueba en otros modelos. |
| 10 (API 29) | Probablemente funcione, porque la app apunta a `targetSdk 28`. |
| 11 o superior | Puede que el sistema exija certificado de CA y dominio del servidor. |

## Certificados

Copia los archivos a un pendrive o al almacenamiento de la TV y elígelos desde la app.

- **CA** (`.pem`, `.crt`, `.cer`, `.der`): la CA que firmó el certificado de tu servidor RADIUS. En una instalación típica de FreeRADIUS es `/etc/freeradius/3.0/certs/ca.pem`. En Android 5 y 6 solo se usa el primer certificado del archivo.
- **Dominio del servidor:** el nombre (DNS) que aparece en el certificado del servidor. Requiere Android 6 o superior.
- **Usuario** (`.p12`, `.pfx`): solo para EAP-TLS. Si la TV no puede leer un archivo creado con OpenSSL 3, vuelve a exportarlo en el formato antiguo:

  ```bash
  openssl pkcs12 -export -legacy -in usuario.crt -inkey usuario.key -out usuario.p12
  ```

> Si **no eliges un certificado de CA**, la app no valida el servidor: un atacante podría suplantar el punto de acceso y capturar tus credenciales. Hazlo solo en redes de confianza.

### Permisos

Se piden solo al usar la función que los necesita: **ubicación** para buscar redes (lo exige Android) y **almacenamiento** para leer certificados.

## Instalación

1. Descarga el APK desde la sección **Releases**.
2. En la TV, activa los **orígenes desconocidos** para la app con la que vayas a instalar: *Ajustes → Preferencias del dispositivo → Seguridad y restricciones*.
3. Pasa el APK a la TV de alguna de estas formas:
   - Con *Send Files to TV*.
   - Con un pendrive.
   - Con ADB: `adb install WiFiEnterpriseTV.apk`.

   Si la TV todavía no tiene red, puedes conectarla un momento al punto de acceso del móvil.
4. Si ya existe en la TV una red con el mismo nombre creada desde Ajustes, **olvídala** primero.
5. Abre **WiFi Enterprise**, rellena los datos y pulsa **Conectar**.

> **Si instalaste la 1.0.0 antes del 31 de diciembre de 2026:** estaba firmada con otra clave y las versiones actuales no se instalan encima. Desinstálala primero. Al hacerlo, Android borra las redes WiFi que creó la app, así que pasa antes el APK a la TV (o usa un pendrive) y ten a mano los datos de la red.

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
./gradlew assembleDebug

# firmado con tu propia clave:
KEYSTORE=/ruta/mi-clave.jks KEY_ALIAS=release KEYSTORE_PASSWORD=... ./gradlew assembleRelease
```

Para actualizar una versión ya instalada, el APK debe estar firmado con la misma clave.

### Publicar una versión

Guarda el APK firmado como `releases/WiFiEnterpriseTV-X.Y.Z.apk` y sube el commit a `main` junto con la etiqueta `vX.Y.Z`. GitHub Actions crea la Release.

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

Se aceptan issues y pull requests.

## Licencia

[MIT](LICENSE)
