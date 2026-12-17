package com.danielape.eartide.ui

/** All information om appen, visas inne i appen (ingen webbläsare) */
object AppInfo {
    val about = listOf(
        "Vad är Eartide?" to "Eartide är en app för poddar och ljudböcker. Upptäck nya poddar, följ dem du gillar, lyssna på ljudböcker och fortsätt alltid där du slutade. Appen är gratis, du behöver inget konto och det finns ingen reklam.",
        "Det här kan du göra" to "• Hem visar nya avsnitt från poddarna du följer, det du har börjat lyssna på och vad som är populärt i Eartide.\n• Podcast och Ljudböcker har sök, utvalda, topplistor, det senaste och kategorier.\n• Bibliotek samlar din kö, sparade avsnitt, nedladdningar och historik.\n• Spelaren har hastighet, sovtimer, hoppa fram och tillbaka, kö och delning.\n• Ladda ner avsnitt och lyssna utan internet.\n• Exportera poddarna du följer som en OPML-fil och ta med dem till en annan app.",
        "Så fungerar det" to "Eartide har en katalog med poddar och ljudböcker som väljs ut av oss. Avsnitten spelas direkt från poddarnas och ljudböckernas egna flöden (RSS), så de kommer alltid från upphovsmännen själva. Nya avsnitt hämtas när du öppnar appen eller drar nedåt för att uppdatera.",
        "Ljudböcker" to "Ljudböckerna visas i kapitelordning från början. Många ljudböcker kommer från LibriVox, där frivilliga läser in böcker som är fria att lyssna på (public domain).",
        "Upphovsrätt" to "Poddarna och ljudböckerna tillhör sina upphovsmän. Eartide lagrar inga ljudfiler, utan spelar dem från upphovsmännens egna flöden. Omslagen visas i mindre storlek via bildtjänsten wsrv.nl så att de laddar snabbare. Vill du att en podd eller ljudbok ska tas bort ur Eartide, kontakta oss så gör vi det.",
        "Tack" to "Eartide är byggt med Swift och SwiftUI på iPhone och Kotlin och Jetpack Compose på Android. Katalogen ligger hos Supabase.",
    )
    val privacy = listOf(
        "Kort sagt" to "Eartide samlar inte in några personuppgifter. Allt du gör i appen stannar på din telefon.",
        "Inget konto" to "Du behöver inget konto för att använda Eartide. Appen frågar inte efter e-post, telefonnummer eller annat som kan identifiera dig. Namnet du kan skriva in visas bara i din egen app.",
        "Det som sparas på telefonen" to "Vilka poddar och ljudböcker du följer, var du är i ett avsnitt, din kö, sparade och nedladdade avsnitt, din historik och dina inställningar sparas bara på din egen telefon. Inget av det skickas till oss. Tar du bort appen, eller väljer Återställ appen i inställningarna, försvinner allt.",
        "Ingen reklam och ingen spårning" to "Appen har ingen reklam och inga verktyg för statistik, analys eller spårning. Vi vet inte vem som använder appen eller vad du lyssnar på.",
        "Vad appen hämtar från internet" to "Appen hämtar listan över poddar och ljudböcker från vår katalog hos Supabase, avsnitten från poddarnas egna flöden och omslagen via bildtjänsten wsrv.nl. Som vid all trafik på internet kan dessa tjänster se din telefons IP-adress när den hämtar något, men vi samlar inte in den och använder den inte till något.",
        "Sources with search" to "If you add a source that can search, what you search for is sent to the service that the source uses. Lists from such a source are also loaded from that service.",
        "Admin" to "Bara de som sköter katalogen loggar in, med ett adminkonto. Deras e-postadress används enbart för inloggningen.",
        "Barn" to "Eartide samlar inte in uppgifter om någon, och därför inte heller om barn.",
        "Ändringar" to "Ändras policyn uppdaterar vi den här texten i appen. Senast uppdaterad 8 december 2026.",
    )
    val terms = listOf(
        "Användning" to "Eartide är gratis att använda för att lyssna på poddar och ljudböcker för eget bruk.",
        "Innehållet" to "Poddarna och ljudböckerna görs av andra och tillhör sina upphovsmän. Vi ansvarar inte för vad som sägs i dem. Om något innehåll är olämpligt eller inte borde finnas i Eartide, kontakta oss så tittar vi på det.",
        "Tillgänglighet" to "Vi försöker hålla appen och katalogen igång, men kan inte lova att allt alltid fungerar. Ett flöde kan till exempel sluta fungera om upphovsmannen tar bort det.",
        "Ändringar" to "Appen och de här villkoren kan ändras. Senast uppdaterade 8 december 2026.",
    )
    val contact = listOf(
        "Hör av dig" to "Har du hittat ett fel, har en idé eller vill tipsa om en podd eller ljudbok som borde finnas i Eartide? Vill du som upphovsman att något tas bort? Hör av dig så svarar vi så snart vi kan.",
        "Så når du oss" to "Skriv till oss på projektets sida på GitHub, under Issues:\ngithub.com/Daniel-ape/eartide/issues\n\nDu kan kopiera adressen med knappen nedan.",
    )
    const val contactAddress = "https://github.com/Daniel-ape/eartide/issues"

    fun page(kind: String): Pair<String, List<Pair<String, String>>> = when (kind) {
        "privacy" -> "Integritetspolicy" to privacy
        "terms" -> "Användarvillkor" to terms
        "contact" -> "Kontakt och support" to contact
        else -> "Om Eartide" to about
    }
}
