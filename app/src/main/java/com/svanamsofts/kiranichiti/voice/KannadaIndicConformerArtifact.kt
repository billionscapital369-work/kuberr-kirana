package com.svanamsofts.kiranichiti.voice

import java.io.File

/** Immutable identity for the reviewed AI4Bharat Kannada CTC export. */
object KannadaIndicConformerArtifact {
    const val REPOSITORY = "mobilebytesensei/betterflow-indicconformer-ctc"
    const val REVISION = "6afe42b0c7f9697031e933bec1e63f29e58e167b"
    const val SOURCE_REPOSITORY = "ai4bharat/indicconformer_stt_kn_hybrid_ctc_rnnt_large"
    const val SOURCE_REVISION = "c42a17ebe0c461cb230664c2e46c42f381973a5b"
    const val SOURCE_SHA256 = "c3c461b6382097c72164b64e9af4b126f7932d9ff35b0cf9523fc4eb2873c852"

    const val MODEL_BYTES = 140_337_395L
    const val MODEL_SHA256 = "16d950f36cfdb01eecc827dfa7b153562fff7e0aa4a81f6fe3011fa061a352d2"
    const val TOKENS_BYTES = 67_605L
    const val TOKENS_SHA256 = "ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2"

    const val MODEL_ASSET = "kannada-indicconformer/model.int8.onnx"
    const val TOKENS_ASSET = "kannada-indicconformer/tokens.txt"
    const val MODEL_LICENSE = "MIT"

    fun modelPack(directory: File) = KannadaModelPackSpec(
        directory = directory,
        modelBytes = MODEL_BYTES,
        modelSha256 = MODEL_SHA256,
        tokensBytes = TOKENS_BYTES,
        tokensSha256 = TOKENS_SHA256,
    )
}
