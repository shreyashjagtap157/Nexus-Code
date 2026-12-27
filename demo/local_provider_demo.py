#!/usr/bin/env python3
"""Minimal local OpenAI-compatible mock server for exercising Anvil Code end to end.
Run: python3 demo/local_provider_demo.py
Then configure an OpenAI (Chat) provider with Base URL http://127.0.0.1:8089/v1 and Auth: None.
"""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer

STEP = 0

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.endswith("/models"):
            self._json({"data": [{"id": "demo-coder-1"}]})
        else:
            self._json({"status": "ok"})

    def do_POST(self):
        global STEP
        length = int(self.headers.get("Content-Length", "0"))
        body = json.loads(self.rfile.read(length) or b"{}")
        stream = body.get("stream", False)
        STEP += 1

        if STEP == 1:
            msg = {
                "role": "assistant",
                "content": "Let me record a short plan first.",
                "tool_calls": [{
                    "id": "call_plan_1",
                    "type": "function",
                    "function": {"name": "update_plan", "arguments": json.dumps({"steps": ["List workspace files", "Summarize findings"]})}
                }]
            }
            finish = "tool_calls"
        elif STEP == 2:
            msg = {
                "role": "assistant",
                "content": "Inspecting the project directory.",
                "tool_calls": [{
                    "id": "call_list_2",
                    "type": "function",
                    "function": {"name": "list_dir", "arguments": json.dumps({"path": "", "recursive": True})}
                }]
            }
            finish = "tool_calls"
        else:
            STEP = 0
            msg = {
                "role": "assistant",
                "content": "Completed workspace inspection successfully.",
                "tool_calls": [{
                    "id": "call_done_3",
                    "type": "function",
                    "function": {"name": "finish_task", "arguments": json.dumps({"summary": "Listed project files via local demo provider."})}
                }]
            }
            finish = "tool_calls"

        if not stream:
            self._json({
                "id": "chatcmpl-demo",
                "choices": [{"index": 0, "message": msg, "finish_reason": finish}],
                "usage": {"prompt_tokens": 50, "completion_tokens": 25}
            })
        else:
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.end_headers()
            chunk = {"id": "chatcmpl-demo", "choices": [{"index": 0, "delta": msg, "finish_reason": finish}], "usage": {"prompt_tokens": 50, "completion_tokens": 25}}
            self.wfile.write(f"data: {json.dumps(chunk)}\n\n".encode())
            self.wfile.write(b"data: [DONE]\n\n")

    def _json(self, payload):
        data = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

if __name__ == "__main__":
    print("Serving demo OpenAI-compatible provider on http://127.0.0.1:8089/v1")
    HTTPServer(("127.0.0.1", 8089), Handler).serve_forever()
