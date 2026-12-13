package com.nexusstock.voice

import kotlinx.coroutines.flow.Flow

/** Lo que va ocurriendo mientras se escucha al usuario. */
sealed interface SpeechEvent {
    /** El micrófono está abierto y listo. */
    data object Ready : SpeechEvent

    /** Nivel de la voz normalizado entre 0 y 1, para animar la UI. */
    data class Level(val value: Float) : SpeechEvent

    /** Transcripción provisional mientras el usuario sigue hablando. */
    data class Partial(val text: String) : SpeechEvent

    /** Transcripción definitiva. Termina la escucha. */
    data class Final(val text: String) : SpeechEvent

    /** La escucha terminó con un error. Termina la escucha. */
    data class Error(val reason: SpeechError) : SpeechEvent
}

enum class SpeechError(val userMessage: String) {
    /** No se oyó nada o no se entendió. No es un fallo grave. */
    NO_MATCH("No te he entendido. Prueba otra vez."),
    NO_PERMISSION("Nexus necesita permiso de micrófono para escucharte. Puedes darlo en Ajustes > Aplicaciones > NexusStock."),
    NETWORK("Sin conexión a internet no puedo reconocer tu voz. Conéctate a una red Wi-Fi o activa los datos y vuelve a intentarlo."),
    LANGUAGE_MISSING("Falta el paquete de voz en español. Añádelo en Ajustes > Sistema > Idiomas > Voz > Reconocimiento de voz en el dispositivo, o conéctate a internet."),
    BUSY("El micrófono está ocupado. Espera un momento y vuelve a intentarlo."),
    UNAVAILABLE("El reconocimiento de voz no está disponible en este dispositivo."),
    OTHER("No he podido escucharte. Vuelve a intentarlo.")
}

/**
 * Convierte voz en texto. La UI y el ViewModel solo conocen esta interfaz,
 * no la API de Android (inversión de dependencias, patrón Adapter).
 */
interface SpeechRecognizerService {
    val isAvailable: Boolean

    /**
     * Abre el micrófono y emite eventos hasta un [SpeechEvent.Final] o un [SpeechEvent.Error].
     * Al cancelar la recogida del flujo se deja de escuchar.
     */
    fun listen(): Flow<SpeechEvent>
}
