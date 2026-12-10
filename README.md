# MamaOS

<p align="center"><img src="web/logo-512.png" width="140" alt="Logo MamaOS"></p>

## Descargas directas

| APK | Enlace |
|---|---|
| **MamaOS Pro** | [MamaOS-Pro-0.2.0.apk](https://hzczkctotjlqengreyko.supabase.co/storage/v1/object/public/mamaos/apk/MamaOS-Pro-0.2.0.apk) |
| **MamaOS Basic** (solo launcher) | [MamaOS-Basic-0.2.0.apk](https://hzczkctotjlqengreyko.supabase.co/storage/v1/object/public/mamaos/apk/MamaOS-Basic-0.2.0.apk) |

Página promocional: [web/index.html](web/index.html) (con capturas reales en [web/img](web/img)).


Una sola APK de Android con **dos roles** que se eligen al abrirla por primera vez:

| Rol | Para quién | Qué hace |
|---|---|---|
| 👵 **Teléfono de Mamá** | La persona mayor | Launcher con hora/fecha gigantes e iconos enormes, 4 estilos de alto contraste, optimizador por ADB, botón SOS, ubicación compartida, bloqueo de instalaciones, mensajes de voz a pantalla completa |
| 🛡️ **Control MamaOS** | El familiar | Ver ubicación y batería, recibir alertas (SOS, batería baja, apagado, sin conexión), enviar mensajes de voz, aprobar/rechazar instalaciones, cambiar el estilo del launcher a distancia |

Referencias de diseño en [`docs/referencias/`](docs/referencias/).

## Dos APKs

| APK | Paquete | Para qué |
|---|---|---|
| **MamaOS Pro** (`pro`) | `com.mamaos` | Completa: Teléfono de Mamá + Control MamaOS con relay cifrado |
| **MamaOS Basic** (`basic`) | `com.mamaos.test` | Solo launcher + optimizador. Sin Control, sin emparejamiento, sin ubicación ni red. El SOS llama directo al primer contacto. Se puede instalar junto a la completa |

```
./gradlew assembleFullDebug     # app/build/outputs/apk/full/debug/app-full-debug.apk
./gradlew assemblePruebaDebug   # app/build/outputs/apk/prueba/debug/app-prueba-debug.apk
```

## Estilos del launcher

1. **Botones de colores** – cuadrícula de 2 columnas con colores vivos y SOS rojo.
2. **Claro y limpio** – tarjetas blancas con borde.
3. **Oscuro con letras amarillas** – lista de botones anchos, máximo contraste (por defecto).
4. **Un solo botón** – solo la hora, la fecha y un botón gigante en el centro que abre la app que elijas (WhatsApp, YouTube, etc.). Se elige en Ajustes o desde Control.

Todos muestran hora, fecha y batería en grande. Los contactos favoritos aparecen como botones grandes con nombre y relación. El botón Atrás nunca saca a Mamá del launcher.
**Ajustes:** mantener presionado el reloj 1 segundo → PIN (por defecto `1234`, cámbialo).

## Seguridad y cifrado

- Emparejamiento por **QR**: Control genera un `pairId` y una **clave AES‑256** aleatorios. La clave solo viaja dentro del QR, nunca por internet.
- Cada mensaje (ubicación, audio, alertas, ajustes) va cifrado con **AES‑256‑GCM** y el `pairId` como dato autenticado: si alguien altera un mensaje o intenta reutilizarlo desde otro par, se rechaza.
- En el teléfono, la clave se guarda envuelta con el **Android Keystore**.
- El servidor (Supabase) solo guarda cajas cifradas, y cada par solo puede leer su propio buzón (RLS por la cabecera `x-pair-id`). Funciona por WiFi o con datos móviles.
- **Transparencia:** el teléfono de Mamá muestra siempre la notificación *"MamaOS está cuidando este teléfono"*, que avisa con quién se comparte la ubicación.

## Alertas que recibe Control

| Evento | Cómo se detecta |
|---|---|
| 🚨 SOS | Botón S.O.S. en el launcher (también llama al primer contacto favorito) |
| 🔋 Batería baja / descargándose | ≤ 15 % sin cargador |
| 📴 Apagado o reinicio | Evento `ACTION_SHUTDOWN` |
| 🔴 Sin conexión | Más de 15 min sin señal: apagado, sin batería, sin internet o en **modo descarga** (el modo descarga/Odin apaga Android, así que se detecta como "sin conexión") |
| 📦 Pidió instalar una app | Botón "Pedir instalar una app" en *Todas las apps* |
| ⚠️ Instaló una app | Aviso si se instaló algo, indicando si tenía aprobación |
| ✅ Escuchó tu mensaje | Confirmación al reproducir el audio |

## Pantalla de inicio: apps, tamaño, contraste y PIN (v0.2.0)

- **Apps por estilo:** cada estilo guarda su lista de botones (hasta 12; en *Botones gigantes* de 1 a 4). Se edita en Ajustes → "Botones en pantalla", o **dejando presionado un botón** en la pantalla de inicio (pide el PIN): cambiar app, agregar otro botón o quitarlo.
- **Botón PANTALLA:** Mamá cambia sola tamaño (Pequeño, Normal, Grande, Muy grande), modo claro/oscuro y alto contraste. También desde Ajustes y, en Pro, a distancia desde Control.
- **PIN de ajustes (1234 de fábrica):** protege la pantalla de Ajustes (se abre manteniendo presionada la hora) y la edición de botones. Ajustes avisa mientras siga en 1234. En Pro, Control puede poner un PIN nuevo a distancia; en Basic, si se olvida, hay que borrar los datos de la app.

## Bloqueo de instalaciones

Para que Android **impida** instalar apps sin aprobación de Control, MamaOS debe ser *device owner*. Se configura una vez por ADB:

```
adb shell dpm set-device-owner com.mamaos/.senior.MamaDeviceAdmin
```

> Android solo lo permite si el teléfono **no tiene cuentas** (Google, Samsung…). Quítalas temporalmente, ejecuta el comando y vuelve a agregarlas.

Con esto se bloquea instalar apps (Play Store y APK) y desinstalar MamaOS. Cuando Control aprueba una solicitud, la instalación queda permitida 15 minutos y luego se vuelve a bloquear sola. *Nota:* mientras el bloqueo está activo, la Play Store tampoco actualiza apps; aprueba una ventana de vez en cuando para que se actualicen.
Si no está configurado como *device owner*, MamaOS igual avisa a Control de cada app instalada.

Para quitarlo: Ajustes de MamaOS → "Cambiar rol", o `adb shell dpm remove-active-admin com.mamaos/.senior.MamaDeviceAdmin` (debug).

## Optimizador (opcional, sin PC, con Shizuku)

**Es opcional en ambas APKs:** MamaOS funciona igual sin optimizar; en Ajustes se puede tocar LISTO sin hacerlo.

Las optimizaciones se ejecutan desde el propio teléfono con [Shizuku](https://shizuku.rikka.app/), que da permisos de ADB sin computadora:

1. Instalar **Shizuku** desde la Play Store (MamaOS tiene un botón).
2. *Ajustes → Acerca del teléfono →* tocar 7 veces **Número de compilación**.
3. *Opciones de desarrollador →* activar **Depuración inalámbrica** (con WiFi).
4. En Shizuku: **Iniciar con depuración inalámbrica → Emparejar** y escribir el código que aparece en la notificación.
5. En MamaOS → Ajustes → **Optimizar el teléfono (opcional)** → *Dar permiso a MamaOS* → marcar lo que se quiera → **OPTIMIZAR AHORA**.

| Paso | Qué hace | ¿Se deshace? |
|---|---|---|
| Permisos especiales | `WRITE_SECURE_SETTINGS`, ajustes del sistema, sin límite de batería | — |
| Animaciones rápidas | 0.5x | ✅ |
| Letra extra grande | 130 % | ✅ |
| Negrita y alto contraste | texto más legible | ✅ |
| Pantalla 5 minutos | no se apaga mientras lee | ✅ |
| Toques tolerantes | mantener presionado = 1 s | ✅ |
| Ahorro de batería | sin búsqueda WiFi/BT de fondo | ✅ |
| Desactivar apps innecesarias | lista conocida de apps de fábrica (`pm disable-user`) | ✅ |
| Liberar espacio | `pm trim-caches` | — |
| Pantalla de inicio | deja MamaOS como launcher | — |
| Bloquear instalaciones (*solo completa, desmarcado*) | `dpm set-device-owner`; requiere quitar antes las cuentas | — |

El botón **"Deshacer los pasos marcados"** revierte los cambios. Los scripts de [`tools/`](tools/) siguen disponibles para quien prefiera hacerlo desde una PC.

## Servidor (relay cifrado)

MamaOS usa el proyecto Supabase **motivos-gk** compartiendo base con otra app, por eso todo lo suyo lleva el prefijo
`mamaos_` (tabla `public.mamaos_mailbox` y función `public.mamaos_pair()`): no toca ninguna tabla existente.
El esquema está en [`docs/supabase.sql`](docs/supabase.sql) (ya aplicado como migración `mamaos_mailbox`).

Para compilar, crea `local.properties` (no se sube a git):
```
sdk.dir=C:/Android/sdk
MAMAOS_RELAY_URL=https://hzczkctotjlqengreyko.supabase.co
MAMAOS_RELAY_KEY=<anon key del proyecto: Supabase → Project Settings → API>
```
y compila (ver *Dos APKs*).

Instala **la misma APK** en ambos teléfonos y elige el rol en cada uno.

## Puesta en marcha

1. **Teléfono del familiar:** abrir MamaOS → *Control MamaOS* → escribir nombres → **Generar QR**.
2. **Teléfono de Mamá:** abrir MamaOS → *Teléfono de Mamá* → conceder permisos → **Escanear QR** → *Poner MamaOS como pantalla de inicio* → elegir estilo → agregar contactos → **LISTO**.
3. (Opcional) Optimizar con Shizuku desde Ajustes.

## Estructura

```
app/src/main/java/com/mamaos/
├── MainActivity.kt          # elección de rol y navegación
├── core/                    # CryptoBox (AES-GCM + Keystore), Relay (Supabase), Pairing (QR), Prefs, Notifier
├── senior/                  # LauncherScreen (4 estilos), GuardianService, InstallGuard, Optimizer,
│                            # VoiceMessageActivity (pantalla completa), SeniorSettingsScreen
└── control/                 # ControlScreen, ControlService, VoiceRecorder
tools/optimizar.ps1 | .sh    # optimización por ADB desde la PC
docs/supabase.sql            # esquema del buzón cifrado
```

## Pendiente / ideas

- Notificaciones push (FCM) en lugar de consultar el servidor cada 15–20 s, para ahorrar batería.
- Geocercas (avisar si sale de una zona).
