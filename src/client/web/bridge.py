import asyncio
import re
import websockets

PORT_JAVA_TEXT = 8080
PORT_JAVA_FILE = 8081
PORT = 8082
HOST = "127.0.0.1"


async def handle_client(ws):
    state: dict = {"client_id": None, "upload_writer": None, "upload_remaining": 0}
    reader, writer = await asyncio.open_connection(HOST, PORT_JAVA_TEXT)

    # receive from browser and send to java
    async def ws_to_tcp():
        try:
            async for msg in ws:
                if isinstance(msg, bytes):
                    f_writer = state["upload_writer"]
                    if f_writer is not None:
                        try:
                            f_writer.write(msg)
                            await f_writer.drain()
                            state["upload_remaining"] -= len(msg)
                            if state["upload_remaining"] <= 0:
                                try:
                                    f_writer.close()
                                    await f_writer.wait_closed()
                                except Exception:
                                    pass
                                state["upload_writer"] = None
                                await ws.send("[SYSTEM] Upload completed.")
                        except Exception as e:
                            print(f"Upload chunk error: {e}")
                            state["upload_writer"] = None
                            state["upload_remaining"] = 0
                            try:
                                f_writer.close()
                            except Exception:
                                pass
                            await ws.send("[ERROR] Upload failed.")
                    continue
                if msg.startswith("__WEB_UPLOAD_FILE_START__|"):
                    try:
                        _, transfer_id, size_str = msg.split("|", 2)
                        _, f_writer = await asyncio.open_connection(HOST, PORT_JAVA_FILE)
                        header = f"[SENDER] {transfer_id} {state['client_id']}\n"
                        f_writer.write(header.encode("utf-8"))
                        await f_writer.drain()
                        state["upload_writer"] = f_writer
                        state["upload_remaining"] = int(size_str)
                    except Exception as e:
                        print(f"Upload chunk error: {e}")
                        state["upload_writer"] = None
                        state["upload_remaining"] = 0
                        await ws.send("[ERROR] Cannot connect to file server.")
                    continue
                writer.write((msg + "\n").encode("utf-8"))
                await writer.drain()
        except Exception as e:
            print(f"Websocket -> TCP error: {e}")

    # read from java and send to browser
    async def tcp_to_ws():
        try:
            while True:
                res = await reader.readline()
                # fasly value: False, None, 0, 0.0, "", [], {}, set(), tuple()
                if not res:
                    print("[BRIDGE] Java TCP connection closed.")
                    break
                text: str = res.decode("utf-8").rstrip("\r\n")
                if "[ERROR] DisplayName contains characters" in text:
                    await ws.send(text)
                    await ws.send("Re-enter display name: ")
                    continue
                if "Client ID" in text and ":" in text:
                    state["client_id"] = text.split(":")[-1].strip()
                if (
                    text.startswith("[FILE] You accepted the file transfer request")
                    and state["client_id"]
                ):
                    m = re.search(
                        r"for '(.+?)' \((\d+) bytes\)\. \[ID: ([^\]]+)\]", text
                    )
                    if m:
                        file_name: str = m.group(1)
                        file_size: int = int(m.group(2))
                        transfer_id: str = m.group(3)
                        asyncio.create_task(
                            dowload_file(transfer_id, file_name, file_size)
                        )
                await ws.send(text)
        except Exception as e:
            print(f"TCP -> Websocket error: {e}")

    async def dowload_file(transfer_id, file_name, file_size):
        writer = None
        try:
            reader, writer = await asyncio.open_connection(HOST, PORT_JAVA_FILE)
            header = f"[RECEIVER] {transfer_id} {state['client_id']}\n"
            writer.write(header.encode("utf-8"))
            await writer.drain()
            await ws.send(
                f"__WEB_DOWNLOAD_FILE_START__|{transfer_id}|{file_name}|{file_size}"
            )
            remaining = file_size
            while remaining > 0:
                chunk: bytes = await reader.read(min(16384, remaining))
                if not chunk:
                    break
                await ws.send(chunk)
                remaining -= len(chunk)
            if remaining > 0:
                await ws.send(f"[ERROR] Download interrupted.")
            else:
                await ws.send(f"__WEB_DOWNLOAD_FILE_END__|{transfer_id}")
        except Exception as e:
            print(f"Websocket -> File TCP error: {e}")
        finally:
            if writer is not None:
                writer.close()
                await writer.wait_closed()

    t1: asyncio.Task = asyncio.create_task(ws_to_tcp())
    t2: asyncio.Task = asyncio.create_task(tcp_to_ws())
    try:
        await asyncio.wait([t1, t2], return_when=asyncio.FIRST_COMPLETED)
    finally:
        print("[BRIDGE] Closing WebSocket handler.")
        t1.cancel()
        t2.cancel()
        writer.close()
        try:
            await writer.wait_closed()
        except Exception:
            pass
        if state["upload_writer"] is not None:
            state["upload_writer"].close()


async def main():
    #ping_interval each 30s bridge send ping package to browser
    #ping_timeout bridge wait maximum 120s for browser to send a pong package
    async with websockets.serve(handle_client, HOST, PORT, max_size=1048576, ping_interval=45, ping_timeout=30):
        print(f"WebSocket Bridge is running at ws://{HOST}:{PORT}")
        await asyncio.Future()


asyncio.run(main())
