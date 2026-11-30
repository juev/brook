package org.evsyukov.brook.data.translation

import org.evsyukov.brook.data.translation.BergamotModelStore.Artifact

// Pinned Mozilla Remote Settings translations-models records. Keep both files from the same pair/version.
private const val MOZILLA_ATTACHMENTS = "https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/"
internal const val DEFAULT_OFFLINE_LANGUAGE = "ru"

internal val offlineModels: Map<String, List<Artifact>> = mapOf(
    "ende" to listOf(
        Artifact("model.ende.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "23db71e7-b6d9-45eb-a47d-0290d7d8ef63.bin", 31_561_787,
            "8df29d9494d19f47fd5d97c6a73474c6f657e9f81c1a607c431d02befdf3810f"),
        Artifact("vocab.ende.spm", MOZILLA_ATTACHMENTS + "261225ea-5a52-455b-981c-7d09c6e6da3c.spm", 810_073,
            "69f730becafa48e3bb2c244eab66456877c08959a02f2bd5519b5a3088b62f9c"),
    ),
    "enes" to listOf(
        Artifact("model.enes.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "a4ba0e94-16de-4058-9a44-5bbbbb3c8640.bin", 31_561_787,
            "3b1c399511c01c84c36fae5c0524df44096288efdc8236e182b5c97d7ad2244c"),
        Artifact("vocab.enes.spm", MOZILLA_ATTACHMENTS + "170634fd-511a-4a28-b723-0a1025c67feb.spm", 816_054,
            "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad"),
    ),
    "enfr" to listOf(
        Artifact("model.enfr.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "e0d7f3ee-163a-4b0a-8e44-8b208b39477d.bin", 31_561_787,
            "6322e296d4fecfe395a8d5723da4ec37ecbe6d7613bb1dfcf4b28e2a47498b68"),
        Artifact("vocab.enfr.spm", MOZILLA_ATTACHMENTS + "c7c1bcf3-71f6-425a-a6ed-403bd9a0a759.spm", 814_404,
            "783abf3abe075afdf8d85d233994bef2c3a064e935ab1bed946820aff6ac002a"),
    ),
    "enit" to listOf(
        Artifact("model.enit.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "29ae0d70-5e37-49e8-8da6-3e2c58da61d1.bin", 31_561_787,
            "248f47568788ecc351da7e5e07064d4153b4f71e011364ae2c931ffeec4d1cc2"),
        Artifact("vocab.enit.spm", MOZILLA_ATTACHMENTS + "d9d5ffa9-b919-4491-9ab6-3dec34459768.spm", 812_724,
            "3ef0211d4ae6db21440892f180f2019fe2bfc110a330ffa9d2eca9665e4f2bc5"),
    ),
    "enpl" to listOf(
        Artifact("model.enpl.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "640bd7ef-a977-417f-903c-00b5217cb7de.bin", 31_561_787,
            "b0b59716bcc8f46b8dc6ab5c32a2732acaad42a5a6d9ae9b472526a1bb0d71d4"),
        Artifact("vocab.enpl.spm", MOZILLA_ATTACHMENTS + "dd8a3019-bd2f-405e-b95d-0cce7a29be2d.spm", 821_612,
            "2000f182efa8ce5f69bc3f9e574666b5bc2c0af684eedd32f69d15aa9021ea85"),
    ),
    "enpt" to listOf(
        Artifact("model.enpt.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "357d1004-e004-4f93-bbb5-b6b90641e9b4.bin", 31_561_787,
            "07892fd2544ee79dcb643615d8f2debb9793fae16842e87c328e27a3dd26a770"),
        Artifact("vocab.enpt.spm", MOZILLA_ATTACHMENTS + "e5688e52-a5c1-458b-9dbb-459fdcec0b7d.spm", 816_726,
            "d9f46182823d5bbc84201252b2dfcac28f63e561f0ec827ed858f241864c9def"),
    ),
    "enru" to listOf(
        Artifact("model.enru.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "a6257317-71eb-4ca0-83ce-279c77f7b613.bin", 42_992_955,
            "0ef9a209c5edc46692750e7505b3695655b1c7c3ec73058b641201ef18c481ce"),
        Artifact("vocab.enru.spm", MOZILLA_ATTACHMENTS + "fcd0f93e-defa-4990-9592-370fb368e81d.spm", 904_455,
            "56ee63e14e8cb926c394242adc3ed7cc602644c3d33058cff2ce2959d52a6258"),
    ),
    "enuk" to listOf(
        Artifact("model.enuk.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "6c69578a-1f77-44ce-993d-4d37c81e081e.bin", 31_561_787,
            "ed8bb4a811e1c45a259e91052080d25e5c8b4e2df0e59cb1521c04a57855ef97"),
        Artifact("vocab.enuk.spm", MOZILLA_ATTACHMENTS + "ffea5811-fcfe-486e-8812-6284bd33ee3a.spm", 922_077,
            "4dd6a91feff71e745395dcc0d52f885848ca0d843d5f70628ca51b3be1b70b45"),
    ),
    "deen" to listOf(
        Artifact("model.deen.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "f44b1b1b-9df6-4ece-971e-0e5ce96fae54.bin", 31_561_787,
            "3e6f7c2c2425d10824797270b382bee718ff34af2cab9308841c82ca46dc6f20"),
        Artifact("vocab.deen.spm", MOZILLA_ATTACHMENTS + "8ad4d93e-21e6-4862-81d5-c1c3a7d0767b.spm", 810_073,
            "69f730becafa48e3bb2c244eab66456877c08959a02f2bd5519b5a3088b62f9c"),
    ),
    "esen" to listOf(
        Artifact("model.esen.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "d7256ea9-7731-4f15-866c-62998eef93b9.bin", 31_561_787,
            "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033"),
        Artifact("vocab.esen.spm", MOZILLA_ATTACHMENTS + "8695cc3d-7897-4c29-808b-bc983a93d1cd.spm", 816_054,
            "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad"),
    ),
    "fren" to listOf(
        Artifact("model.fren.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "8ef78b1c-df6c-49fc-8cae-cf8c0c2a6630.bin", 31_561_787,
            "15f997bc0d13808b0b0fbd0786e684a3c8a52adcd8071844b76123fdacbf2b90"),
        Artifact("vocab.fren.spm", MOZILLA_ATTACHMENTS + "11ecb9da-60dd-4b39-aa12-27883099294b.spm", 814_404,
            "783abf3abe075afdf8d85d233994bef2c3a064e935ab1bed946820aff6ac002a"),
    ),
    "iten" to listOf(
        Artifact("model.iten.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "a6e3de84-6612-4546-a4ef-b658ee23ca08.bin", 31_561_787,
            "21b70978ce2f3b4da7a06b5de86a09abe3acd30b9eee1b2ebb3582b9bad790bf"),
        Artifact("vocab.iten.spm", MOZILLA_ATTACHMENTS + "51b5a437-9daa-481e-a9bc-311f2b3f490c.spm", 812_724,
            "3ef0211d4ae6db21440892f180f2019fe2bfc110a330ffa9d2eca9665e4f2bc5"),
    ),
    "plen" to listOf(
        Artifact("model.plen.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "dd8a7ab8-b12f-4ad4-8827-0922510df232.bin", 31_561_787,
            "06dbab3baa3bbceab746bc6a3bba807878f38536382c03acddf59d3edf3b5d94"),
        Artifact("vocab.plen.spm", MOZILLA_ATTACHMENTS + "47b0f4cd-7d3c-4cf5-b7b4-0aecfbdc51f6.spm", 821_612,
            "2000f182efa8ce5f69bc3f9e574666b5bc2c0af684eedd32f69d15aa9021ea85"),
    ),
    "pten" to listOf(
        Artifact("model.pten.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "6a2cb71f-cf08-431a-a4a2-22e450750408.bin", 31_561_787,
            "7b854f1ec5a485dd33efd7c1bc01dd7d5a57f566957c5e47722af333f0ce9157"),
        Artifact("vocab.pten.spm", MOZILLA_ATTACHMENTS + "9f79e7dc-18ca-4ee7-ad79-2935e46b7d9a.spm", 816_726,
            "d9f46182823d5bbc84201252b2dfcac28f63e561f0ec827ed858f241864c9def"),
    ),
    "ruen" to listOf(
        Artifact("model.ruen.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "20260901210056--9781ee2a-d15e-4fe8-893d-687193373fff--37b65106-c6cd-4ed2-a28e-3acd72725429.bin", 31_561_787,
            "aa0efa194b3dbd2da129ba0b8db8ef139126cb0914e57072f62061294746f1e2"),
        Artifact("vocab.ruen.spm", MOZILLA_ATTACHMENTS + "20260901210058--222363ca-4a98-48a9-9162-65acdffc2572--ba370dc8-709d-42cd-b68c-83b912bd3e38.spm", 952_371,
            "de8af5f87e231ee4016cec4bb482e6b584cb1ca34dcb624fc7b8398f25bb35df"),
    ),
    "uken" to listOf(
        Artifact("model.uken.intgemm.alphas.bin", MOZILLA_ATTACHMENTS + "31e03e41-af47-4de2-9420-f6fd206e0114.bin", 17_141_051,
            "2e7b8bc9d2569d8b4ae244e964cdc343a0aa3735cc83ecb664be84a37cb45f48"),
        Artifact("vocab.uken.spm", MOZILLA_ATTACHMENTS + "3155c3f0-b486-40f3-bfdd-1b3b734cc171.spm", 886_410,
            "8b51480dfc4ca2d7a08d2bfdaa9e57353ca97e6cf3d5f9aba4c0179d3665bfc0"),
    ),
)

internal val offlineTargets = offlineModels.keys.filter { it.startsWith("en") }.map { it.drop(2) } + "en"

internal fun offlineRoute(source: String, target: String): List<String>? {
    val direct = source + target
    val pivot = listOf(source + "en", "en" + target)
    return when {
        direct in offlineModels -> listOf(direct)
        pivot.all(offlineModels::containsKey) -> pivot
        else -> null
    }
}
