@main
struct Tests {
    static func main() {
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
    }
}
