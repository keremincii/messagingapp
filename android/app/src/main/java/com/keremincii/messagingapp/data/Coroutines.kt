package com.keremincii.messagingapp.data

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching]'in coroutine'lere uygun hali.
 *
 * Normal runCatching her hatayı yakalar, CancellationException dahil. Ama
 * coroutine'ler iptal edildiklerini bu istisnayla öğrenir; onu yutmak iptali
 * bozar (ör. ekran kapandığı halde iş devam eder ya da iptal "hata" diye
 * gösterilir). Bu yüzden iptali yakalamayıp tekrar fırlatıyoruz.
 */
inline fun <T> runSuspendCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
