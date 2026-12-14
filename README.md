<img width="2816" height="1536" alt="Gemini_Generated_Image_rtqpj9rtqpj9rtqp" src="https://github.com/user-attachments/assets/c526ea21-4a39-4130-b490-3fc93e19f139" />

# NexusStock

Aplicación Android para gestionar el inventario de una empresa, con **Nexus**, un asistente integrado que entiende órdenes escritas en lenguaje natural ("añade 10 tornillos", "¿cuántos tornillos hay?") y las aplica directamente sobre el inventario.

Diseño moderno y minimalista: fondo negro con rejilla gris, acentos en azul eléctrico y texto blanco.

## Funcionalidades

- **Inicio**: resumen con número de productos, unidades totales, valor del inventario y productos con stock bajo.
- **Inventario**: listado con búsqueda, alta y edición de productos y ajuste rápido de stock con los botones `+` / `−`.
- **Nexus (chat)**: asistente con IA (Groq · `gpt-oss-120b`) que consulta y modifica el inventario mediante *tool calling*. Sin conexión o sin API key funciona en modo básico con reglas locales.
- **Voz en el chat**: dictado con el micrófono y modo conversación manos libres en el que Nexus te escucha y responde en voz alta.
- Persistencia local con Room: los datos se guardan en el dispositivo.

## Nexus con IA (Groq)

Nexus envía tu mensaje a Groq junto con una lista de herramientas (`listar_productos`, `ajustar_stock`, `guardar_producto`, `eliminar_producto`, `stock_bajo`…). El modelo decide qué herramientas usar, la app las ejecuta contra la base de datos local y el modelo redacta la respuesta. Así entiende peticiones libres como *"entraron 20 cajas de cartón a 1,50 € y avísame de lo que haya que reponer"*.

### Configurar la clave de Groq

La clave no va dentro del APK. Cada usuario la introduce desde la app:

1. Crear una clave gratuita en [console.groq.com/keys](https://console.groq.com/keys).
2. En la pestaña **Nexus**, pulsar el icono de ajustes (⚙) y pegar la clave.
3. Pulsar **Guardar**. Nexus pasa a modo IA al momento; desde el mismo menú se puede cambiar o borrar.

La clave se guarda en las preferencias privadas de la app (`nexus_settings`) y se excluye de las copias de seguridad de Android.

## Voz: dictado y modo conversación

- **Dictado**: pulsa el micrófono del campo de texto y habla. La transcripción aparece en directo en el campo y puedes corregirla antes de enviarla. Vuelve a pulsarlo para parar.
- **Modo conversación**: con el campo vacío, el botón de la onda abre el modo manos libres. Nexus escucha, ejecuta la orden, lee la respuesta en voz alta y vuelve a escuchar. Toca el círculo para interrumpirle mientras habla y pulsa *Terminar conversación* para salir. Si no oye nada dos veces seguidas, se pausa solo.
- Usa el reconocimiento de voz (`SpeechRecognizer`) y la síntesis (`TextToSpeech`) que trae Android, en español, sin claves ni librerías extra. El permiso de micrófono se pide la primera vez que lo usas.
- Si cortas la conversación mientras Nexus está pensando, la orden termina igualmente y la respuesta aparece en el chat, para no dejar el inventario a medias.
- Arquitectura: el paquete `voice/` define las interfaces `SpeechRecognizerService` y `SpeechSynthesizer`, y sus adaptadores de Android (patrón Adapter). El `ChatViewModel` solo conoce las interfaces, por eso se prueba con dobles falsos.

### Modo básico (respaldo)

Si no hay API key, o falla la conexión antes de tocar el inventario, Nexus responde con reglas locales. Si la conexión falla después de haber hecho cambios, no repite la orden, para no aplicarla dos veces.

### Comandos del modo básico

| Acción | Ejemplo |
|---|---|
| Añadir stock (crea el producto si no existe) | `añade 10 tornillos` |
| Retirar stock | `quita 3 unidades de tornillos` |
| Consultar stock | `¿cuántos tornillos hay?` · `stock de tornillos` |
| Ver todo | `lista` · `inventario` |
| Productos bajo mínimos | `stock bajo` |
| Buscar | `busca torn` |
| Eliminar producto | `elimina tornillos` |
| Ver ayuda | `ayuda` |

## Tecnologías

- **Kotlin** + **Jetpack Compose** (Material 3)
- **Room** para la base de datos local
- **Navigation Compose**
- **Coroutines / Flow** + `StateFlow`
- **Groq API** (`openai/gpt-oss-120b`) con *tool calling*, usando `HttpURLConnection` y `org.json` sin librerías extra
- Inyección de dependencias manual (`AppContainer`)

## Arquitectura: MVVM

```
Vista (Compose)  ──eventos──▶  ViewModel  ──▶  Repositorio  ──▶  Room (DAO)
      ▲                            │
      └──────── StateFlow ◀────────┘
```

- **Modelo**: datos y lógica de acceso (`data/`). La UI solo conoce la interfaz `InventoryRepository`.
- **Vista**: pantallas Compose sin lógica de negocio (`ui/**/…Screen.kt`).
- **ViewModel**: expone un `UiState` inmutable mediante `StateFlow` y recibe las acciones del usuario (`ui/**/…ViewModel.kt`).

## Estructura del proyecto

```
app/src/main/java/com/nexusstock/
├── NexusStockApp.kt          # Application: crea el AppContainer
├── MainActivity.kt
├── di/AppContainer.kt        # Dependencias (BD, repositorio, bot)
├── data/
│   ├── model/                # Product, ChatMessage
│   ├── local/                # Room: entidad, DAO y base de datos
│   └── repository/           # Inventario y ajustes (clave de Groq) + implementaciones
├── bot/
│   ├── NexusBot.kt           # Elige IA o modo básico (respaldo)
│   ├── GroqNexus.kt          # Conversación con Groq + bucle de herramientas
│   ├── InventoryTools.kt     # Herramientas que el modelo puede invocar
│   ├── GroqClient.kt         # Llamada HTTP a la API de Groq
│   └── RuleBasedNexus.kt     # Reglas locales sin conexión
├── voice/                    # Micrófono y voz: interfaces y adaptadores de Android
└── ui/
    ├── theme/                # Colores, tipografía y tema oscuro
    ├── components/           # Fondo con rejilla, tarjetas
    ├── navigation/           # NavHost + barra inferior
    ├── dashboard/            # Pantalla de inicio
    ├── inventory/            # Listado y editor de productos
    └── chat/                 # Chat con Nexus y ajustes de la IA
```

## Cómo ejecutarlo

1. Abrir el proyecto en **Android Studio** (versión reciente con soporte para AGP 9).
2. Esperar a que Gradle sincronice.
3. Ejecutar la configuración `app` en un emulador o dispositivo con **Android 8.0 (API 26)** o superior.

Desde terminal:

```bash
./gradlew assembleDebug
```

Tests del bot (reglas locales y bucle de herramientas con una API simulada) y del chat por voz (con reconocedor y sintetizador falsos):

```bash
./gradlew testDebugUnitTest
```

## Próximos pasos

- Mover la llamada a Groq a un backend para que el usuario no tenga que aportar su propia clave.
- Guardar el historial del chat.
- Categorías y filtros avanzados.
- Lectura de códigos de barras.
- Sincronización en la nube y multiusuario.
