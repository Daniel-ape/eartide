import Foundation

/// The database for the shared catalog (Supabase). Optional: without it the app uses charts and sources.
/// Fill in from Supabase: Project Settings > API > Project URL and publishable key.
/// The key is public; the rules in the database protect the data.
enum Config {
    static let supabaseURL = ""
    static let supabaseKey = ""
}
