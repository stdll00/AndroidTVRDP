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
    @State private var stopping = false
    @State private var details = ""

    private func bringForward(_ process: Process) {
        guard process.isRunning else { return }
        NSRunningApplication(processIdentifier: process.processIdentifier)?
            .activate(options: [.activateAllWindows, .activateIgnoringOtherApps])
    }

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
            if connection.arguments == nil {
                Text(connection.session.isEmpty && connection.mode != .desktop
                     ? "共有するセッション ID を入力してください。"
                     : "PC 名または IPv4 と、共有時は数字のセッション ID を確認してください。")
                    .font(.callout).foregroundStyle(.orange)
            }
            if !details.isEmpty {
                DisclosureGroup("エラーの詳細") {
                    ScrollView {
                        Text(details).font(.caption.monospaced()).textSelection(.enabled)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }.frame(height: 110)
                }
            }
            Divider()
            HStack {
                Text(status).font(.callout).fixedSize(horizontal: false, vertical: true)
                Spacer()
                if let client {
                    Button("SDL を表示") { bringForward(client) }
                    Button("切断") {
                        stopping = true
                        if client.isRunning { client.terminate() }
                    }.disabled(stopping)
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
        details = ""
        stopping = false
        status = "接続しています…"
        do {
            let task = try launchClient(arguments: args) { result in
                DispatchQueue.main.async {
                    client = nil
                    status = stopping ? "切断しました" : result.message
                    if !stopping && (result.signal || result.status != 0) {
                        details = String(result.output.suffix(3000))
                    }
                }
            }
            client = task
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) {
                guard client === task, !stopping else { return }
                status = "SDL で接続中"
                bringForward(task)
            }
        } catch {
            status = error.localizedDescription
        }
    }
}
