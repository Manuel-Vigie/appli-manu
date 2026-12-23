package fr.mesphotos.faces

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.sqrt

/** Un visage trouvé : son cadre (en fractions de l'image, 0 à 1) et son empreinte de 128 nombres (normalisée). */
class FoundFace(val left: Float, val top: Float, val right: Float, val bottom: Float, val embedding: FloatArray) {
    val area: Float get() = (right - left) * (bottom - top)
}

/**
 * Trouve les visages (Google ML Kit, modèle fourni avec l'appli) puis calcule l'empreinte de chacun (SFace, OpenCV Zoo,
 * ONNX Runtime). Tout se passe sur le téléphone : aucune photo n'est envoyée nulle part.
 * À appeler depuis un fil d'arrière-plan (Dispatchers.IO ou Default).
 */
class FaceEngine(private val context: Context) {
    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setMinFaceSize(0.06f)
                .build(),
        )
    }
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val session: OrtSession by lazy {
        val model = File(context.filesDir, "sface.onnx")
        if (!model.exists() || model.length() < 1_000_000) {
            val tmp = File(context.filesDir, "sface.onnx.tmp")
            context.assets.open("faces/sface.onnx").use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(model)
        }
        env.createSession(model.absolutePath, OrtSession.SessionOptions())
    }

    /** Les visages assez grands et assez nets de [bitmap] (déjà à l'endroit), avec leur empreinte. */
    fun faces(bitmap: Bitmap): List<FoundFace> {
        val width = bitmap.width
        val height = bitmap.height
        val found = Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)))
        if (found.isEmpty()) return emptyList()
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val out = ArrayList<FoundFace>()
        for (face in found) {
            val box = face.boundingBox
            // Trop petit : l'empreinte ne serait pas fiable.
            if (box.width() < 48 || box.width() < width * 0.05f) continue
            val eyeA = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: continue
            val eyeB = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: continue
            val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: continue
            val mouthA = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: continue
            val mouthB = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: continue
            // Gauche / droite de l'IMAGE, quel que soit le côté que ML Kit appelle « gauche ».
            val eyes = listOf(eyeA, eyeB).sortedBy { it.x }
            val mouth = listOf(mouthA, mouthB).sortedBy { it.x }
            val points = listOf(eyes[0], eyes[1], nose, mouth[0], mouth[1])
            val embedding = embed(pixels, width, height, points) ?: continue
            out += FoundFace(
                (box.left.toFloat() / width).coerceIn(0f, 1f),
                (box.top.toFloat() / height).coerceIn(0f, 1f),
                (box.right.toFloat() / width).coerceIn(0f, 1f),
                (box.bottom.toFloat() / height).coerceIn(0f, 1f),
                embedding,
            )
        }
        return out
    }

    private fun embed(pixels: IntArray, width: Int, height: Int, src: List<PointF>): FloatArray? {
        // Gabarit classique d'un visage de 112 x 112 (yeux, nez, coins de la bouche).
        val dst = arrayOf(
            floatArrayOf(38.2946f, 51.6963f), floatArrayOf(73.5318f, 51.5014f), floatArrayOf(56.0252f, 71.7366f),
            floatArrayOf(41.5493f, 92.3655f), floatArrayOf(70.7299f, 92.2041f),
        )
        var sx = 0f; var sy = 0f; var dx = 0f; var dy = 0f
        for (i in 0 until 5) { sx += src[i].x; sy += src[i].y; dx += dst[i][0]; dy += dst[i][1] }
        sx /= 5; sy /= 5; dx /= 5; dy /= 5
        var dot = 0f; var cross = 0f; var norm = 0f
        for (i in 0 until 5) {
            val ax = src[i].x - sx; val ay = src[i].y - sy
            val bx = dst[i][0] - dx; val by = dst[i][1] - dy
            dot += ax * bx + ay * by
            cross += ax * by - ay * bx
            norm += ax * ax + ay * ay
        }
        if (norm < 1e-3f) return null
        val a = dot / norm
        val b = cross / norm
        val det = a * a + b * b
        if (det < 1e-8f) return null
        val tx = dx - (a * sx - b * sy)
        val ty = dy - (b * sx + a * sy)
        val size = 112
        val data = FloatArray(3 * size * size)
        val plane = size * size
        for (v in 0 until size) {
            for (u in 0 until size) {
                // Position correspondante dans la photo (transformation inverse).
                val ux = u - tx
                val vy = v - ty
                val x = (a * ux + b * vy) / det
                val y = (-b * ux + a * vy) / det
                val x0 = Math.floor(x.toDouble()).toInt()
                val y0 = Math.floor(y.toDouble()).toInt()
                val fx = x - x0
                val fy = y - y0
                var r = 0f; var g = 0f; var bl = 0f
                for (k in 0 until 4) {
                    val px = x0 + (k and 1)
                    val py = y0 + (k shr 1)
                    val w = (if (k and 1 == 1) fx else 1 - fx) * (if (k shr 1 == 1) fy else 1 - fy)
                    if (px < 0 || py < 0 || px >= width || py >= height) continue
                    val c = pixels[py * width + px]
                    r += w * ((c shr 16) and 0xFF)
                    g += w * ((c shr 8) and 0xFF)
                    bl += w * (c and 0xFF)
                }
                val i = v * size + u
                // SFace attend du RVB brut (0 à 255), sans autre réglage.
                data[i] = r
                data[plane + i] = g
                data[2 * plane + i] = bl
            }
        }
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, size.toLong(), size.toLong()))
        try {
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val raw = (result[0].value as Array<FloatArray>)[0]
                var sum = 0f
                for (v in raw) sum += v * v
                val length = sqrt(sum)
                if (length < 1e-6f) return null
                return FloatArray(raw.size) { raw[it] / length }
            }
        } finally {
            tensor.close()
        }
    }

    fun close() {
        runCatching { detector.close() }
        runCatching { session.close() }
    }
}
