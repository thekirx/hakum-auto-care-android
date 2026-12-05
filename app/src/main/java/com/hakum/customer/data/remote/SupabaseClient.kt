package com.hakum.customer.data.remote

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest

object SupabaseClient {

    val client = createSupabaseClient(
        supabaseUrl = "https://ksofhhfufcdqrizuijfk.supabase.co",
        supabaseKey = "sb_publishable_NoubZHzJVp3I7ST4yBNSZA__Kptnw10"
    ) {
        install(Auth)
        install(Postgrest)
    }
}
