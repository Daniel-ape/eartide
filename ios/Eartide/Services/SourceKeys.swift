import Foundation
import Security

/// Keys that the user has for services in their sources. Stored in the keychain, and never part of the source file.
enum SourceKeys {
    private static func query(_ source: String, _ host: String? = nil) -> [CFString: Any] {
        var q: [CFString: Any] = [kSecClass: kSecClassGenericPassword, kSecAttrService: "eartide.source." + SourceFormat.hash(source)]
        if let host { q[kSecAttrAccount] = host }
        return q
    }

    static func get(_ source: String, _ host: String) -> String? {
        var q = query(source, host)
        q[kSecReturnData] = true
        var out: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return String(decoding: d, as: UTF8.self)
    }

    static func set(_ source: String, _ host: String, _ key: String) throws {
        var q = query(source, host)
        q[kSecValueData] = Data(key.utf8)
        q[kSecAttrAccessible] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        guard SecItemAdd(q as CFDictionary, nil) == errSecSuccess else { throw SourceError("The key could not be saved.") }
    }

    static func removeAll(_ source: String) {
        SecItemDelete(query(source) as CFDictionary)
    }
}
