package org.evsyukov.brook.data.translation

import org.evsyukov.brook.data.translation.BergamotModelStore.Artifact

// Pinned Mozilla Remote Settings translations-models records. Keep both files from the same pair/version.
private const val MOZILLA_ATTACHMENTS = "https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/"
internal const val DEFAULT_OFFLINE_LANGUAGE = "ru"

internal val offlineModels: Map<String, List<Artifact>> = mapOf(
    "de" to listOf(
        Artifact("model.ende.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "23db71e7-b6d9-45eb-a47d-0290d7d8ef63.bin", 31_561_787,
            "8df29d9494d19f47fd5d97c6a73474c6f657e9f81c1a607c431d02befdf3810f"),
        Artifact("vocab.ende.spm", MOZILLA_ATTACHMENTS + "261225ea-5a52-455b-981c-7d09c6e6da3c.spm", 810_073,
            "69f730becafa48e3bb2c244eab66456877c08959a02f2bd5519b5a3088b62f9c"),
    ),
    "es" to listOf(
        Artifact("model.enes.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "a4ba0e94-16de-4058-9a44-5bbbbb3c8640.bin", 31_561_787,
            "3b1c399511c01c84c36fae5c0524df44096288efdc8236e182b5c97d7ad2244c"),
        Artifact("vocab.enes.spm", MOZILLA_ATTACHMENTS + "170634fd-511a-4a28-b723-0a1025c67feb.spm", 816_054,
            "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad"),
    ),
    "fr" to listOf(
        Artifact("model.enfr.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "e0d7f3ee-163a-4b0a-8e44-8b208b39477d.bin", 31_561_787,
            "6322e296d4fecfe395a8d5723da4ec37ecbe6d7613bb1dfcf4b28e2a47498b68"),
        Artifact("vocab.enfr.spm", MOZILLA_ATTACHMENTS + "c7c1bcf3-71f6-425a-a6ed-403bd9a0a759.spm", 814_404,
            "783abf3abe075afdf8d85d233994bef2c3a064e935ab1bed946820aff6ac002a"),
    ),
    "it" to listOf(
        Artifact("model.enit.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "29ae0d70-5e37-49e8-8da6-3e2c58da61d1.bin", 31_561_787,
            "248f47568788ecc351da7e5e07064d4153b4f71e011364ae2c931ffeec4d1cc2"),
        Artifact("vocab.enit.spm", MOZILLA_ATTACHMENTS + "d9d5ffa9-b919-4491-9ab6-3dec34459768.spm", 812_724,
            "3ef0211d4ae6db21440892f180f2019fe2bfc110a330ffa9d2eca9665e4f2bc5"),
    ),
    "pl" to listOf(
        Artifact("model.enpl.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "640bd7ef-a977-417f-903c-00b5217cb7de.bin", 31_561_787,
            "b0b59716bcc8f46b8dc6ab5c32a2732acaad42a5a6d9ae9b472526a1bb0d71d4"),
        Artifact("vocab.enpl.spm", MOZILLA_ATTACHMENTS + "dd8a3019-bd2f-405e-b95d-0cce7a29be2d.spm", 821_612,
            "2000f182efa8ce5f69bc3f9e574666b5bc2c0af684eedd32f69d15aa9021ea85"),
    ),
    "pt" to listOf(
        Artifact("model.enpt.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "357d1004-e004-4f93-bbb5-b6b90641e9b4.bin", 31_561_787,
            "07892fd2544ee79dcb643615d8f2debb9793fae16842e87c328e27a3dd26a770"),
        Artifact("vocab.enpt.spm", MOZILLA_ATTACHMENTS + "e5688e52-a5c1-458b-9dbb-459fdcec0b7d.spm", 816_726,
            "d9f46182823d5bbc84201252b2dfcac28f63e561f0ec827ed858f241864c9def"),
    ),
    DEFAULT_OFFLINE_LANGUAGE to listOf(
        Artifact("model.enru.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "a6257317-71eb-4ca0-83ce-279c77f7b613.bin", 42_992_955,
            "0ef9a209c5edc46692750e7505b3695655b1c7c3ec73058b641201ef18c481ce"),
        Artifact("vocab.enru.spm", MOZILLA_ATTACHMENTS + "fcd0f93e-defa-4990-9592-370fb368e81d.spm", 904_455,
            "56ee63e14e8cb926c394242adc3ed7cc602644c3d33058cff2ce2959d52a6258"),
    ),
    "uk" to listOf(
        Artifact("model.enuk.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "6c69578a-1f77-44ce-993d-4d37c81e081e.bin", 31_561_787,
            "ed8bb4a811e1c45a259e91052080d25e5c8b4e2df0e59cb1521c04a57855ef97"),
        Artifact("vocab.enuk.spm", MOZILLA_ATTACHMENTS + "ffea5811-fcfe-486e-8812-6284bd33ee3a.spm", 922_077,
            "4dd6a91feff71e745395dcc0d52f885848ca0d843d5f70628ca51b3be1b70b45"),
    ),
)
