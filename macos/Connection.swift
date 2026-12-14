import Foundation

enum Mode: String, CaseIterable {
    case desktop = "通常接続"
    case view = "閲覧のみ"
    case control = "操作を依頼"
}

struct Connection {
    var host = ""
    var user = ""
    var mode = Mode.view
    var session = ""

    var arguments: [String]? {
        let server = host.trimmingCharacters(in: .whitespaces)
        let account = user.trimmingCharacters(in: .whitespaces)
        guard !server.isEmpty, server.utf8.count <= 253,
              server.range(of: #"^[A-Za-z0-9][A-Za-z0-9._-]*\z"#, options: .regularExpression) != nil,
              !account.contains(where: { $0.isNewline || $0 == "\0" }) else { return nil }

        var args = ["/v:" + server]
        if !account.isEmpty { args.append("/u:" + account) }
        if mode != .desktop {
            guard session.utf8.allSatisfy({ (48...57).contains($0) }),
                  let id = UInt32(session) else { return nil }
            args.append("/shadow:\(id)" + (mode == .control ? ",control" : ""))
        }
        return args
    }
}
