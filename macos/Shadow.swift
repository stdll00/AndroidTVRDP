import SwiftUI
import AppKit

@main
struct ShadowApp: App {
    var body: some Scene {
        Window("Shadow RDP", id: "connection") {
            ConnectionView()
        }
        .windowResizability(.contentSize)
    }
}

struct ConnectionView: View {
    @State private var connection = Connection()
    @State private var client: Process?
    @State private var status = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Label("Shadow RDP", systemImage: "desktopcomputer")
                .font(.title.bold())
            Group {
                Picker("接続方法", selection: $connection.mode) {
                    ForEach(Mode.allCases, id: \.self) { mode in
                        Text(mode.rawValue).tag(mode)
                    }
                }
                .pickerStyle(.segmented).labelsHidden()
                Grid(alignment: .leading, verticalSpacing: 12) {
                    GridRow {
                        Text("接続先")
                        TextField("PC 名または IPv4 アドレス", text: $connection.host)
                    }
                    GridRow {
                        Text("ユーザー名")
                        TextField("DOMAIN\\user（省略可）", text: $connection.user)
                    }
                    if connection.mode != .desktop {
                        GridRow {
                            Text("セッション ID")
                            TextField("Windows の quser で確認した番号", text: $connection.session)
                        }
                    }
                }
            }.disabled(client != nil)
            Text(connection.mode == .desktop
                 ? "通常の RDP 接続です。接続先の画面がロックされる場合があります。"
                 : "接続先のユーザーに同意を求めます。パスワードは次の画面で入力してください。")
                .foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            Divider()
            HStack {
                Text(status).font(.callout).fixedSize(horizontal: false, vertical: true)
                Spacer()
                if let client {
                    Button("切断") {
                        if client.isRunning { client.terminate() }
                    }
                } else {
                    Button("接続", action: connect)
                        .buttonStyle(.borderedProminent)
                        .keyboardShortcut(.defaultAction)
                        .disabled(connection.arguments == nil)
                }
            }
        }
        .padding(24).frame(width: 470)
        .onDisappear { if client?.isRunning == true { client?.terminate() } }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.willTerminateNotification)) { _ in
            if client?.isRunning == true { client?.terminate() }
        }
    }

    private func connect() {
        guard client == nil, let args = connection.arguments else { return }
        let task = Process()
        task.executableURL = Bundle.main.url(forAuxiliaryExecutable: "sdl-freerdp")
        task.arguments = args
        task.terminationHandler = { finished in
            let code = finished.terminationStatus
            let stopped = finished.terminationReason == .uncaughtSignal
            DispatchQueue.main.async {
                client = nil
                status = code == 0 || stopped ? "切断しました" :
                    "接続が終了しました（\(code)）。接続先、権限、認証情報を確認してください。"
            }
        }
        do {
            try task.run()
            client = task
            status = "SDL ウィンドウで接続を確認してください"
        } catch {
            status = error.localizedDescription
        }
    }
}
