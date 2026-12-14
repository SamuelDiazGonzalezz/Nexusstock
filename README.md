<img width="2816" height="1536" alt="NexusStock" src="https://github.com/user-attachments/assets/c526ea21-4a39-4130-b490-3fc93e19f139" />

# NexusStock

Aplicación Android para gestionar el inventario de una empresa, con **Nexus**, un asistente integrado que entiende órdenes escritas o habladas en lenguaje natural ("añade 10 tornillos", "¿cuántos tornillos hay?") y las aplica directamente sobre el inventario.

Diseño moderno y minimalista: fondo negro con rejilla gris, acentos en azul eléctrico y texto blanco.

Trabajo final de **Programación de Aplicaciones Móviles Nativas (PAMN)**, ULPGC, curso 2026-27.

## Autores

Grupo **G21**:

- **Samuel Díaz González** ([@SamuelDiazGonzalezz](https://github.com/SamuelDiazGonzalezz))
- **Jorge Correa Méndez** ([@JorgeCorreaMendez](https://github.com/JorgeCorreaMendez))

## Capturas

| Inicio | Inventario | Editor de producto | Ajustes del inventario |
|---|---|---|---|
| <img src="docs/capturas/inicio.png" width="200" alt="Pantalla de Inicio"> | <img src="docs/capturas/inventario.png" width="200" alt="Listado de Inventario"> | <img src="docs/capturas/editor.png" width="200" alt="Editor de producto"> | <img src="docs/capturas/ajustes-inventario.png" width="200" alt="Ajustes del inventario: CSV y eliminar todo"> |

| Chat con Nexus | Modo conversación por voz | Ajustes de la IA |
|---|---|---|
| <img src="docs/capturas/chat.png" width="200" alt="Chat con Nexus"> | <img src="docs/capturas/voz.png" width="200" alt="Modo conversación por voz"> | <img src="docs/capturas/ajustes-ia.png" width="200" alt="Ajustes de la IA"> |

## Funcionalidades

- **Inicio**: resumen con número de productos, unidades totales, valor del inventario y la lista de productos que necesitan reposición. Al pulsar uno se abre su ficha en Inventario.
- **Inventario**: listado con búsqueda, alta y edición de productos y ajuste rápido de stock con los botones `+` / `−`. Las cantidades grandes caben en una línea (se abrevian, p. ej. 1M, solo si no hay sitio).
- **Categorías**: cada producto puede tener varias categorías, elegidas desde un desplegable con búsqueda en el que también se crean nuevas.
- **Stock mínimo**: por defecto es 0, que significa "sin aviso de stock bajo".
- **Borrar con seguridad**: eliminar un producto pide confirmación y después se puede **Deshacer**, recuperando también sus categorías.
- **Nexus (chat)**: asistente con IA (Groq · `gpt-oss-120b`) que consulta y modifica el inventario mediante *tool calling*. Sin conexión o sin clave funciona en modo básico con reglas locales. Desde la ficha de un producto, el botón **Nexus** abre el chat centrado en ese producto.
- **Voz**: dictado en el campo de texto y **modo conversación** manos libres (Nexus escucha, ejecuta la orden, lee la respuesta en voz alta y vuelve a escuchar).
- **Ajustes del inventario** (⚙ en Inventario): importar desde CSV, guardar como archivo CSV, compartir CSV y eliminar todo el inventario (con doble confirmación).
- **CSV**: importar el inventario desde un CSV (con resumen y confirmación antes de tocar nada) y exportarlo para guardarlo o compartirlo, desde los ajustes del inventario o pidiéndoselo a Nexus.
- **Mensajes de error claros**: el usuario ve qué ha pasado y qué puede hacer; el detalle técnico se registra con `Log`.
- Persistencia local con Room: los datos se guardan en el dispositivo.

## Nexus con IA (Groq)

Nexus envía tu mensaje a Groq junto con una lista de herramientas (`listar_productos`, `ajustar_stock`, `guardar_producto`, `eliminar_producto`, `stock_bajo`, `importar_csv`, `exportar_csv`…). El modelo decide qué herramientas usar, la app las ejecuta contra la base de datos local y el modelo redacta la respuesta. Así entiende peticiones libres como *"entraron 20 cajas de cartón a 1,50 € y avísame de lo que haya que reponer"*.

Si el nombre que das se parece a varios productos, o solo a uno sin coincidir exactamente, Nexus pregunta antes de modificar nada.

### Configurar la clave de Groq

La clave **no se incluye en el APK**: cada usuario la introduce desde la app.

1. Crear una clave gratuita en [console.groq.com/keys](https://console.groq.com/keys).
2. Abrir la pestaña **Nexus** y pulsar el icono ⚙ de la cabecera (**Ajustes de la IA**).
3. Pegar la clave y guardar. Nexus confirma en el chat que la IA está activa, sin reiniciar la app.

La clave se guarda en las preferencias privadas de la app y se excluye de las copias de seguridad. Desde el mismo diálogo se puede ver enmascarada (`••••abcd`) o borrar.

### Modo básico (respaldo)

Si no hay clave, o falla la conexión antes de tocar el inventario, Nexus responde con reglas locales. Si la conexión falla después de haber hecho cambios, no repite la orden, para no aplicarla dos veces. En modo básico solo se modifican productos cuyo nombre coincide exactamente.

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
| Exportar | `exporta el inventario` |
| Ver ayuda | `ayuda` |

## Voz

- **Dictado**: micrófono dentro del campo de texto. La transcripción aparece en directo y se puede corregir antes de enviar.
- **Modo conversación**: con el campo vacío, el botón de enviar pasa a ser una onda. Se interrumpe tocando el círculo y se sale con *Terminar conversación*; tras dos silencios seguidos se pausa solo.
- El permiso de micrófono se pide solo al pulsarlo. Si falta el paquete de voz en español o no hay internet, la app explica qué hacer.

## Formato CSV

```
nombre;categorias;cantidad;stock_minimo;precio
Agua 1L;Bebidas|Frío;24;6;0,65
```

Al importar se acepta `;` o `,` como separador, columnas en cualquier orden y archivos guardados con Excel. Solo `nombre` es obligatoria. Si un producto ya existe se reemplazan sus datos, y se puede ver cuáles se repiten antes de confirmar. Al exportar se genera `nexusstock-AAAA-MM-DD.csv`, listo para abrir en Excel en español.

## Versiones

| Componente | Versión |
|---|---|
| Android mínimo (`minSdk`) | 8.0 (API 26) |
| Android objetivo (`targetSdk` / `compileSdk`) | API 36 |
| Android Gradle Plugin | 9.2.1 |
| Gradle (wrapper) | 9.4.1 |
| Kotlin | 2.2.10 (KSP 2.3.4) |
| JDK para compilar | 17 |
| Compose BOM | 2026.02.01 (Material 3) |
| AndroidX Core KTX | 1.16.0 |
| Lifecycle (ViewModel / runtime Compose) | 2.9.4 |
| Activity Compose | 1.10.1 |
| Navigation Compose | 2.9.7 |
| Room | 2.8.4 |
| JUnit (tests) | 4.13.2 |
| kotlinx-coroutines-test (tests) | 1.10.2 |
| org.json (tests) | 20240303 |
| SQLite JDBC (tests de migración) | 3.55.0.0 |
| Modelo de IA | Groq `openai/gpt-oss-120b` |

Probado en un Samsung Galaxy S10e (Android 12) y en el emulador de Android Studio. Desarrollado con Android Studio Rabbit 1 (2026.2.1).

## Tecnologías

- **Kotlin** + **Jetpack Compose** (Material 3)
- **Room** para la base de datos local (relación N:M entre productos y categorías, con migración de la v1 a la v2)
- **Navigation Compose**
- **Coroutines / Flow** + `StateFlow`
- **Groq API** con *tool calling*, usando `HttpURLConnection` y `org.json` sin librerías extra
- `SpeechRecognizer` y `TextToSpeech` de Android para la voz
- Inyección de dependencias manual (`AppContainer`)
- **GitHub Actions**: compila y pasa los tests unitarios en cada pull request

## Arquitectura: MVVM

```
Vista (Compose)  ──eventos──▶  ViewModel  ──▶  Repositorio  ──▶  Room (DAO)
      ▲                            │
      └──────── StateFlow ◀────────┘
```

- **Modelo**: datos y lógica de acceso (`data/`). La UI solo conoce las interfaces `InventoryRepository` y `SettingsRepository`.
- **Vista**: pantallas Compose sin lógica de negocio (`ui/**/…Screen.kt`).
- **ViewModel**: expone un `UiState` inmutable mediante `StateFlow` y recibe las acciones del usuario (`ui/**/…ViewModel.kt`).

Patrones usados: **Repository** (inventario y ajustes), **Adapter** (servicios de voz de Android detrás de interfaces propias) y **Strategy** (política de productos repetidos al importar CSV).

## Estructura del proyecto

```
app/src/main/java/com/nexusstock/
├── NexusStockApp.kt          # Application: crea el AppContainer
├── MainActivity.kt
├── di/AppContainer.kt        # Dependencias (BD, repositorios, bot, voz)
├── data/
│   ├── model/                # Product, ChatMessage
│   ├── local/                # Room: entidades, DAO, base de datos y migraciones
│   ├── csv/                  # Lector, importador y exportador de CSV
│   └── repository/           # InventoryRepository y SettingsRepository + implementaciones
├── bot/
│   ├── NexusBot.kt           # Elige IA o modo básico (respaldo)
│   ├── GroqNexus.kt          # Conversación con Groq + bucle de herramientas
│   ├── InventoryTools.kt     # Herramientas que el modelo puede invocar
│   ├── GroqClient.kt         # Llamada HTTP a la API de Groq
│   ├── ProductMatcher.kt     # Coincidencia de nombres de producto
│   └── RuleBasedNexus.kt     # Reglas locales sin conexión
├── voice/                    # Reconocimiento y síntesis de voz (interfaces + adaptadores)
└── ui/
    ├── theme/                # Colores, tipografía y tema oscuro
    ├── components/           # Fondo con rejilla, tarjetas, cifras adaptables
    ├── navigation/           # NavHost + barra inferior
    ├── dashboard/            # Pantalla de inicio
    ├── inventory/            # Listado y editor de productos
    ├── csv/                  # Elegir y compartir archivos CSV
    └── chat/                 # Chat con Nexus
```

## Cómo compilar y ejecutar

1. Clonar el repositorio:
   ```bash
   git clone https://github.com/SamuelDiazGonzalezz/nexusstock.git
   ```
2. Abrir la carpeta en **Android Studio** (versión reciente con soporte para AGP 9) y esperar a que Gradle sincronice.
3. Ejecutar la configuración `app` en un emulador o dispositivo con **Android 8.0 (API 26)** o superior.
4. Para usar la IA, añadir la clave de Groq desde **Nexus → ⚙ Ajustes de la IA** (ver [Configurar la clave de Groq](#configurar-la-clave-de-groq)). Sin clave la app funciona en modo básico.

Desde terminal:

```bash
./gradlew assembleDebug        # genera app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # tests unitarios
```

El APK de la versión entregada está en la [release v1.0](https://github.com/SamuelDiazGonzalezz/nexusstock/releases/tag/v1.0).

## Pruebas

Tests unitarios en JVM de las reglas locales, el bucle de herramientas con una API simulada, los ViewModel (incluida la voz con reconocedor y sintetizador falsos), la migración de Room, el CSV, la coincidencia de nombres y los mensajes de error. Se ejecutan con `./gradlew testDebugUnitTest` y en GitHub Actions en cada pull request. En total, 104 tests.

## Aportaciones de cada miembro

### Samuel Díaz González

- Creación del repositorio y README inicial (#35).
- Estructura base del proyecto con arquitectura MVVM e inyección de dependencias (#36).
- Persistencia local con Room y patrón Repository (#37).
- Navegación con barra inferior (#38).
- Pantalla de Inicio con el resumen del inventario (#39).
- Pantalla de Inventario: listado, búsqueda, alta, edición y ajuste de stock (#40).
- Chat con Nexus usando Groq y *tool calling* (#41).
- Modo básico de Nexus sin conexión con reglas locales (#42).
- Tests unitarios del bot (#43).
- Diseño visual de la app (tema oscuro con rejilla y acentos azules).

### Jorge Correa Méndez

- Integración continua con GitHub Actions: compilar y pasar los tests en cada PR (#10, PR #15).
- Voz en el chat: dictado y modo conversación, con avisos de permiso, idioma y red (#1, #7, PR #18).
- Clave de Groq desde los ajustes de la app en lugar de dentro del APK (#8, PR #31).
- Varias categorías por producto con migración de Room y stock mínimo 0 por defecto (#28, #29, PR #30).
- Importar y exportar el inventario en CSV desde Inventario y desde el chat (#33, PR #34).
- Mensajes de error comprensibles y registro con `Log` (#4, #23, PR #24).
- Confirmar y deshacer al borrar un producto (#5, PR #46).
- Las reglas y la IA solo modifican productos con el nombre exacto o tras preguntar (#3, PR #45, PR #49).
- Ajustes del inventario: importar, guardar y compartir CSV y eliminar todo el inventario con doble confirmación (PR #34).
- Recuperar las categorías al deshacer un borrado (PR #48) y cerrar el teclado al cerrar el desplegable de categorías (PR #51).
- Inicio: abrir un producto a reponer en Inventario y scroll solo en esa lista (#21, PR #22).
- Abrir el chat de Nexus desde la ficha de un producto (PR #32).
- Mejoras de interfaz y accesibilidad: cantidades grandes en una línea (PR #17), contraste de la burbuja del chat (#6, PR #25), sugerencias del chat (#19, PR #20) y huecos del teclado y de la lista (PR #27, PR #47).
- Organización del repositorio: issues, hitos y etiquetas.

## Licencias

**NexusStock** se distribuye bajo la licencia [MIT](LICENSE).

Librerías de terceros:

| Librería | Licencia |
|---|---|
| AndroidX (Core, Activity, Lifecycle, Navigation, Compose, Material 3, Room) | Apache 2.0 |
| Kotlin y kotlinx-coroutines | Apache 2.0 |
| JUnit 4 (solo tests) | Eclipse Public License 1.0 |
| org.json (solo tests) | Dominio público |
| SQLite JDBC de Xerial (solo tests) | Apache 2.0 |

El servicio de Groq se usa según sus [condiciones de uso](https://groq.com/terms-of-use/). La imagen de cabecera de este README se generó con IA.

## Próximos pasos

- Mover la llamada a Groq a un backend propio.
- Guardar el historial del chat.
- Lectura de códigos de barras.
- Sincronización en la nube y multiusuario.
