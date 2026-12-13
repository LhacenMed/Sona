#!/usr/bin/env python3
"""
Every warning the Kotlin editor shows - the compiler's and IntelliJ's inspections, as VS Code's Kotlin extension
draws them under the code - for the Kotlin files changed since HEAD, or every one with --all. Fails where there is any.

    scripts/inspect.py            # the files changed, staged or not, and new ones
    scripts/inspect.py --staged   # the files about to be committed - what the pre-commit hook checks
    scripts/inspect.py --all      # every Kotlin file
    scripts/inspect.py a.kt b.kt  # these

It asks JetBrains' Kotlin language server, the one the VS Code extension carries: attached to the editor's own while
it runs - the project already read - or started for this alone, which reads the project first. What the project
decides is not worth warning about is turned off, with its reason, in .idea/inspectionProfiles/Project_Default.xml.
"""
import glob, json, os, queue, socket, subprocess, sys, tempfile, threading, time

ROOT = subprocess.run(['git', 'rev-parse', '--show-toplevel'], capture_output=True, text=True, check=True).stdout.strip()
# How long the project's import may take, and how long one file may take to be inspected.
IMPORT_TIMEOUT_S = 1800
FILE_TIMEOUT_S = 180


def kotlin_files(args):
    if args and args[0] not in ('--all', '--staged'):
        return [os.path.abspath(a) for a in args]
    if args[:1] == ['--all']:
        listed = subprocess.run(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '*.kt'], cwd=ROOT, capture_output=True, text=True).stdout
    elif args[:1] == ['--staged']:
        listed = subprocess.run(['git', 'diff', '--cached', '--name-only', '--diff-filter=ACMR', '--', '*.kt'], cwd=ROOT, capture_output=True, text=True).stdout
    else:
        changed = subprocess.run(['git', 'diff', 'HEAD', '--name-only', '--diff-filter=ACMR', '--', '*.kt'], cwd=ROOT, capture_output=True, text=True).stdout
        new = subprocess.run(['git', 'ls-files', '--others', '--exclude-standard', '*.kt'], cwd=ROOT, capture_output=True, text=True).stdout
        listed = changed + new
    return sorted({os.path.join(ROOT, f) for f in listed.split() if f})


def server_dir():
    found = sorted(glob.glob(os.path.expanduser('~/.vscode*/extensions/jetbrains.kotlin-server-*/server')))
    return found[-1] if found else None


class Server:
    """A connection to the language server, speaking LSP over [reader] and [writer]."""

    def __init__(self, reader, writer, process=None):
        self.reader, self.writer, self.process = reader, writer, process
        self.lock, self.pending, self.next_id = threading.Lock(), {}, 0
        self.imported = threading.Event()
        threading.Thread(target=self.read, daemon=True).start()

    def send(self, message):
        body = json.dumps(message).encode()
        with self.lock:
            self.writer(b'Content-Length: %d\r\n\r\n' % len(body) + body)

    def read(self):
        while True:
            headers = {}
            while True:
                line = self.reader.readline()
                if not line:
                    self.imported.set()
                    return
                line = line.decode().strip()
                if not line:
                    break
                name, value = line.split(':', 1)
                headers[name.lower()] = value.strip()
            message = json.loads(self.reader.read(int(headers['content-length'])))
            if 'id' in message and 'method' in message:
                # Asked for settings, it is given none: the project's own decide.
                items = message.get('params', {}).get('items')
                self.send({'jsonrpc': '2.0', 'id': message['id'], 'result': [None] * len(items) if items is not None else None})
            elif 'id' in message:
                answer = self.pending.pop(message['id'], None)
                if answer:
                    answer.put(message)
            elif message.get('method') == 'intellij/importLog' and (message['params'].get('succeeded') or message['params'].get('failed')):
                self.imported.set()

    def request(self, method, params, timeout):
        with self.lock:
            self.next_id += 1
            ask_id = self.next_id
        answer = queue.Queue()
        self.pending[ask_id] = answer
        self.send({'jsonrpc': '2.0', 'id': ask_id, 'method': method, 'params': params})
        return answer.get(timeout=timeout)


def connect():
    # The editor's own, where it runs: the project read already.
    for sock_path in glob.glob(f'/run/user/{os.getuid()}/intellij-lsp-{os.getuid()}/*.sock'):
        try:
            s = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
            s.connect(sock_path)
            return Server(s.makefile('rb'), s.sendall)
        except OSError:
            continue
    server = server_dir()
    if not server:
        sys.exit('inspect: JetBrains\' Kotlin extension for VS Code is not installed - it is what inspects the code.')
    system_path = os.path.join(tempfile.gettempdir(), f'sona-inspect-{os.getuid()}')
    process = subprocess.Popen([f'{server}/bin/intellij-server', '--stdio', f'--system-path={system_path}'],
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)

    def write(data):
        process.stdin.write(data)
        process.stdin.flush()

    return Server(process.stdout, write, process)


def main():
    files = [f for f in kotlin_files(sys.argv[1:]) if os.path.exists(f)]
    if not files:
        return 0
    server = connect()
    root_uri = 'file://' + ROOT
    server.request('initialize', {
        'processId': os.getpid(), 'rootUri': root_uri, 'workspaceFolders': [{'uri': root_uri, 'name': os.path.basename(ROOT)}],
        'clientInfo': {'name': 'Visual Studio Code'}, 'initializationOptions': {'importInspectionProfile': True},
        'capabilities': {'textDocument': {'publishDiagnostics': {}, 'diagnostic': {}}, 'workspace': {'workspaceFolders': True, 'configuration': True}},
    }, timeout=300)
    server.send({'jsonrpc': '2.0', 'method': 'initialized', 'params': {}})
    print(f'inspect: reading the project, then {len(files)} file(s)...', file=sys.stderr, flush=True)
    server.imported.wait(timeout=IMPORT_TIMEOUT_S)
    found = 0
    for path in files:
        uri = 'file://' + path
        server.send({'jsonrpc': '2.0', 'method': 'textDocument/didOpen',
                     'params': {'textDocument': {'uri': uri, 'languageId': 'kotlin', 'version': 1, 'text': open(path).read()}}})
        items = []
        # Asked again once: a file opened a moment ago may not be inspected yet.
        for _ in range(2):
            items = server.request('textDocument/diagnostic', {'textDocument': {'uri': uri}}, timeout=FILE_TIMEOUT_S).get('result', {}).get('items', [])
            if items:
                break
            time.sleep(1)
        server.send({'jsonrpc': '2.0', 'method': 'textDocument/didClose', 'params': {'textDocument': {'uri': uri}}})
        for item in items:
            # Errors and warnings; hints and the like are suggestions, not problems.
            if item.get('severity', 1) <= 2:
                found += 1
                line = item['range']['start']['line'] + 1
                print(f"{os.path.relpath(path, ROOT)}:{line}: [{item.get('code')}] {item['message'].splitlines()[0]}")
    if server.process:
        server.process.terminate()
    print(f'inspect: {found} warning(s) in {len(files)} file(s)', file=sys.stderr)
    return 1 if found else 0


if __name__ == '__main__':
    sys.exit(main())
