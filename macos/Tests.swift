import Foundation

@main
struct Tests {
    static func main() throws {
        var c = Connection(host: " pc.local ", session: "010")
        precondition(c.arguments == ["/v:pc.local", "/shadow:10"])
        c.user = "DOMAIN\\user"
        c.mode = .control
        precondition(c.arguments == ["/v:pc.local", "/u:DOMAIN\\user", "/shadow:10,control"])
        for bad in ["", "-1", "+1", "4294967296", "1,noconsent", "1a", " 2"] {
            c.session = bad
            precondition(c.arguments == nil)
        }
        c.mode = .desktop
        precondition(c.arguments == ["/v:pc.local", "/u:DOMAIN\\user"])
        for bad in ["", "/cert:ignore", "pc /shadow:1", "pc:3389", "pc\n"] {
            c.host = bad
            precondition(c.arguments == nil)
        }
        let failure = ClientExit(status: 6, signal: true, output: "dyld[42]: Library not loaded")
        precondition(failure.message.contains("ライブラリ"))
        let smb = ClientExit(status: 1, signal: false, output: "SMB connection to host failed")
        precondition(smb.message.contains("TCP 445"))
        if CommandLine.arguments.count == 2 {
            let app = Bundle(path: CommandLine.arguments[1])!
            let done = DispatchSemaphore(value: 0)
            let process = try launchClient(in: app, arguments: ["/help"]) { result in
                print(result.output)
                precondition(!result.signal && result.output.contains("/shadow:"))
                done.signal()
            }
            if done.wait(timeout: .now() + 30) != .success {
                process.terminate()
                fatalError("Bundled SDL client did not respond")
            }
        }
    }
}
