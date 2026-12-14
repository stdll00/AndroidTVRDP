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

enum ClientError: LocalizedError {
    case missing
    var errorDescription: String? {
        "SDL クライアントが見つかりません。アプリ全体をコピーし直してください。"
    }
}

struct ClientExit {
    let status: Int32
    let signal: Bool
    let output: String

    var message: String {
        if output.contains("Library not loaded") || output.contains("dyld[") {
            return "必要なライブラリを読み込めません。最新版のアプリを再インストールしてください。"
        }
        if signal { return "SDL が異常終了しました（シグナル \(status)）。" }
        if output.contains("ERRCONNECT_LOGON_FAILURE") { return "認証に失敗しました。ユーザー名とパスワードを確認してください。" }
        if output.contains("SMB connection to") { return "SMB 接続に失敗しました。接続先、アカウント、TCP 445 を確認してください。" }
        if status == 0 { return "SDL が終了しました。" }
        return "接続が終了しました（\(status)）。接続先、権限、認証情報を確認してください。"
    }
}

func launchClient(in bundle: Bundle = .main, arguments: [String],
                  completion: @escaping (ClientExit) -> Void) throws -> Process {
    guard let url = bundle.executableURL?.deletingLastPathComponent()
        .appendingPathComponent("sdl-freerdp"),
          FileManager.default.isExecutableFile(atPath: url.path) else { throw ClientError.missing }

    let task = Process()
    let pipe = Pipe()
    task.executableURL = url
    task.arguments = arguments
    task.standardOutput = pipe
    task.standardError = pipe
    try task.run()
    // Drain continuously so verbose sessions cannot block on a full pipe.
    DispatchQueue.global(qos: .utility).async {
        var tail = Data()
        while true {
            let bytes = pipe.fileHandleForReading.availableData
            if bytes.isEmpty { break }
            tail.append(bytes)
            tail = Data(tail.suffix(65536))
        }
        task.waitUntilExit()
        completion(ClientExit(status: task.terminationStatus,
                              signal: task.terminationReason == .uncaughtSignal,
                              output: String(decoding: tail, as: UTF8.self)))
    }
    return task
}
