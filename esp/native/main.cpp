// A single nonblocking event loop owns Bridge. Slow TCP/HTTP clients cannot
// hold it.
#define WIN32_LEAN_AND_MEAN
#include "bridge.hpp"
#include <algorithm>
#include <chrono>
#include <csignal>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <memory>
#include <sstream>
#include <utility>
#include <windows.h>
#include <winsock2.h>
#include <ws2tcpip.h>
using namespace canbridge;
static volatile std::sig_atomic_t running = 1;
static void stop(int) { running = 0; }
// Console diagnostics use an English fallback. HTTP/TCP error text is left
// unchanged and is localized only by clients at the presentation boundary.
static std::string consoleMessage(const std::string &message) {
  static const std::pair<const char *, const char *> messages[] = {
      {"Socket nonblocking impossible", "Cannot set nonblocking socket"},
      {"Socket indisponible", "Socket unavailable"},
      {"Adresse IPv4 d'écoute invalide", "Invalid listening IPv4 address"},
      {"Port occupé ou inaccessible", "Port busy or inaccessible"},
      {"Winsock indisponible", "Winsock unavailable"},
      {"Argument manquant", "Missing argument"},
      {"Port invalide", "Invalid port"},
      {"Capacité invalide", "Invalid capacity"},
      {"Option inconnue", "Unknown option"},
      {"select échoué", "select failed"}};
  for (const auto &entry : messages)
    if (message == entry.first)
      return entry.second;
  return message;
}
static uint64_t micros() {
  return uint64_t(std::chrono::duration_cast<std::chrono::microseconds>(
                      std::chrono::steady_clock::now().time_since_epoch())
                      .count());
}
static void nonblock(SOCKET s) {
  u_long one = 1;
  if (ioctlsocket(s, FIONBIO, &one) != 0)
    throw std::runtime_error("Socket nonblocking impossible");
}
static SOCKET listener(const std::string &bindAddress, int port) {
  SOCKET s = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP);
  if (s == INVALID_SOCKET)
    throw std::runtime_error("Socket indisponible");
  int reuse = 1;
  setsockopt(s, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<char *>(&reuse),
             sizeof(reuse));
  sockaddr_in address{};
  address.sin_family = AF_INET;
  address.sin_port = htons(u_short(port));
  if (inet_pton(AF_INET, bindAddress.c_str(), &address.sin_addr) != 1) {
    closesocket(s);
    throw std::runtime_error("Adresse IPv4 d'écoute invalide");
  }
  if (bind(s, reinterpret_cast<sockaddr *>(&address), sizeof(address)) != 0 ||
      listen(s, 8) != 0) {
    closesocket(s);
    throw std::runtime_error("Port occupé ou inaccessible");
  }
  nonblock(s);
  return s;
}
static int portOf(SOCKET s) {
  sockaddr_in a{};
  int n = sizeof(a);
  if (getsockname(s, reinterpret_cast<sockaddr *>(&a), &n) != 0)
    return -1;
  return ntohs(a.sin_port);
}
struct Client {
  SOCKET fd = INVALID_SOCKET;
  bool tcp = false, closing = false;
  Session session;
  LineFramer lines;
  std::string input, output;
  uint64_t last = 0;
};
static std::string lower(std::string s) {
  for (char &c : s)
    if (c >= 'A' && c <= 'Z')
      c = char(c + 32);
  return s;
}
static std::string readFile(const std::string &path, size_t max) {
  std::ifstream in(path, std::ios::binary);
  if (!in)
    throw std::runtime_error("Fichier introuvable");
  in.seekg(0, std::ios::end);
  auto n = in.tellg();
  if (n < 0 || uint64_t(n) > max)
    throw std::runtime_error("Fichier trop volumineux");
  in.seekg(0);
  std::string s(size_t(n), '\0');
  if (n && !in.read(&s[0], n))
    throw std::runtime_error("Lecture fichier impossible");
  return s;
}
static std::string httpBytes(HttpResponse r) {
  if (!r.file.empty()) {
    try {
      r.body = readFile(r.file, MaxGzipSize);
    } catch (const std::exception &e) {
      r.status = 500;
      r.type = "text/plain; charset=utf-8";
      r.body = e.what();
    }
  }
  std::ostringstream o;
  o << "HTTP/1.1 " << r.status << " " << (r.status == 200 ? "OK" : "Error")
    << "\r\nContent-Type: " << r.type << "\r\nContent-Length: " << r.body.size()
    << "\r\nConnection: close\r\nCache-Control: "
       "no-store\r\nX-Content-Type-Options: nosniff\r\n";
  for (auto &h : r.headers)
    o << h.first << ": " << h.second << "\r\n";
  o << "\r\n";
  return o.str() + r.body;
}
static void badHttp(Client &c, int status, const std::string &message) {
  HttpResponse r;
  r.status = status;
  Json e;
  e.put("error", message);
  r.body = e.dump();
  c.output = httpBytes(std::move(r));
  c.closing = true;
}
static void handleHttp(Client &c, Bridge &bridge, const std::string &webRoot) {
  auto end = c.input.find("\r\n\r\n");
  if (end == std::string::npos) {
    if (c.input.size() > 16384)
      badHttp(c, 431, "En-têtes trop longs");
    return;
  }
  if (end > 16384) {
    badHttp(c, 431, "En-têtes trop longs");
    return;
  }
  try {
    std::istringstream input(c.input.substr(0, end));
    std::string method, url, version, line;
    input >> method >> url >> version;
    std::getline(input, line);
    if (version != "HTTP/1.1" && version != "HTTP/1.0")
      throw std::runtime_error("Version HTTP invalide");
    if (url.size() > 2048)
      throw std::runtime_error("URL trop longue");
    std::map<std::string, std::string> headers;
    while (std::getline(input, line)) {
      if (!line.empty() && line.back() == '\r')
        line.pop_back();
      auto colon = line.find(':');
      if (colon == std::string::npos)
        throw std::runtime_error("En-tête invalide");
      auto key = lower(line.substr(0, colon)), value = line.substr(colon + 1);
      while (!value.empty() && (value[0] == ' ' || value[0] == '\t'))
        value.erase(0, 1);
      if (headers.count(key))
        throw std::runtime_error("En-tête dupliqué");
      headers[key] = value;
    }
    if (headers.count("transfer-encoding"))
      throw std::runtime_error("Content-Length requis");
    size_t length = 0;
    if (headers.count("content-length")) {
      Json n;
      n.put("n", headers.at("content-length"));
      auto val = counter(n, "n");
      if (val > MaxGzipSize) {
        badHttp(c, 413, "Corps trop volumineux");
        return;
      }
      length = size_t(val);
    }
    if (c.input.size() < end + 4 + length)
      return;
    HttpResponse response;
    auto path = url.substr(0, url.find('?'));
    if (method == "GET" &&
        (path == "/" || path == "/index.html" || path == "/style.css" ||
         path == "/app.js" || path == "/dbc.js" || path == "/i18n.js")) {
      auto name = path == "/" ? "index.html" : path.substr(1);
      response.type = name.find(".html") != std::string::npos
                          ? "text/html; charset=utf-8"
                      : name.find(".css") != std::string::npos
                          ? "text/css; charset=utf-8"
                          : "text/javascript; charset=utf-8";
      try {
        response.body = readFile(webRoot + "/" + name, 512 * 1024);
      } catch (...) {
        response.status = 404;
        response.type = "text/plain; charset=utf-8";
        response.body = "Interface web introuvable; utiliser --web-root";
      }
    } else
      response =
          bridge.http(method, url, c.input.substr(end + 4, length), headers);
    c.output = httpBytes(std::move(response));
    c.input.clear();
    c.closing = true;
  } catch (const std::exception &e) {
    badHttp(c, 400, e.what());
  }
}
int main(int argc, char **argv) {
  try {
    std::signal(SIGINT, stop);
    std::signal(SIGTERM, stop);
    WSADATA data;
    if (WSAStartup(MAKEWORD(2, 2), &data) != 0)
      throw std::runtime_error("Winsock indisponible");
    int webPort = 8888, tcpPort = 29500;
    size_t capacity = 65536;
    std::string directory = "can-data", bindAddress = "0.0.0.0";
    char exe[MAX_PATH];
    GetModuleFileNameA(nullptr, exe, MAX_PATH);
    std::string webRoot =
        (std::filesystem::path(exe).parent_path().parent_path() / "web")
            .string();
    for (int i = 1; i < argc; i++) {
      std::string key = argv[i];
      if (key == "--help") {
        std::cout << "can-bridge [--web 8888] [--tcp 29500] [--data can-data] "
                     "[--capacity 65536] [--bind 0.0.0.0] [--web-root path]\n";
        return 0;
      }
      if (i + 1 >= argc)
        throw std::runtime_error("Argument manquant");
      std::string value = argv[++i];
      if (key == "--data")
        directory = value;
      else if (key == "--bind")
        bindAddress = value;
      else if (key == "--web-root")
        webRoot = value;
      else if (key == "--web" || key == "--tcp") {
        int p = std::stoi(value);
        if (p < 0 || p > 65535)
          throw std::runtime_error("Port invalide");
        if (key == "--web")
          webPort = p;
        else
          tcpPort = p;
      } else if (key == "--capacity") {
        auto n = std::stoull(value);
        if (n < 1 || n > 4 * 1024 * 1024)
          throw std::runtime_error("Capacité invalide");
        capacity = size_t(n);
      } else
        throw std::runtime_error("Option inconnue");
    }
    std::filesystem::create_directories(directory);
    uint64_t start = micros();
    std::string boot =
        std::to_string(GetCurrentProcessId()) + "-" + std::to_string(start);
    Bridge bridge(directory, boot);
    std::vector<Frame> ring(capacity);
    bridge.initRing(ring.data(), capacity);
    bridge.tick(0);
    SOCKET httpListen = listener(bindAddress, webPort),
           tcpListen = listener(bindAddress, tcpPort);
    std::vector<Client> clients;
    Json ports;
    ports.put("http", portOf(httpListen));
    ports.put("tcp", portOf(tcpListen));
    std::cout << ports.dump() << std::endl;
    while (running) {
      bridge.tick(micros() - start);
      fd_set reads, writes;
      FD_ZERO(&reads);
      FD_ZERO(&writes);
      FD_SET(httpListen, &reads);
      FD_SET(tcpListen, &reads);
      for (auto &c : clients) {
        if (!c.closing)
          FD_SET(c.fd, &reads);
        if (!c.output.empty())
          FD_SET(c.fd, &writes);
      }
      timeval timeout{0, 5000};
      int selected = select(0, &reads, &writes, nullptr, &timeout);
      if (selected == SOCKET_ERROR)
        throw std::runtime_error("select échoué");
      auto acceptClient = [&](SOCKET listen, bool tcp) {
        if (!FD_ISSET(listen, &reads))
          return;
        SOCKET fd = accept(listen, nullptr, nullptr);
        if (fd == INVALID_SOCKET)
          return;
        bool busy = clients.size() >= 9 ||
                    (tcp && std::any_of(clients.begin(), clients.end(),
                                        [](const Client &c) { return c.tcp; }));
        if (busy) {
          closesocket(fd);
          return;
        }
        nonblock(fd);
        if (tcp) {
          BOOL one = TRUE;
          setsockopt(fd, IPPROTO_TCP, TCP_NODELAY,
                     reinterpret_cast<char *>(&one), sizeof(one));
        }
        Client c;
        c.fd = fd;
        c.tcp = tcp;
        c.last = micros();
        clients.push_back(std::move(c));
      };
      acceptClient(httpListen, false);
      acceptClient(tcpListen, true);
      for (auto &c : clients) {
        bool dead = false;
        if (FD_ISSET(c.fd, &reads)) {
          char buffer[8192];
          int n = recv(c.fd, buffer, sizeof(buffer), 0);
          if (n == 0)
            dead = true;
          else if (n < 0) {
            if (WSAGetLastError() != WSAEWOULDBLOCK)
              dead = true;
          } else {
            c.last = micros();
            if (c.tcp) {
              auto before = c.lines.dropped();
              for (auto &line : c.lines.feed(std::string(buffer, size_t(n)))) {
                auto reply = bridge.command(c.session, line);
                if (!reply.empty())
                  c.output += reply + "\n";
              }
              if (c.lines.dropped() != before)
                c.output += "{\"type\":\"error\",\"code\":\"line_too_long\","
                            "\"message\":\"2048 bytes maximum\"}\n";
            } else {
              c.input.append(buffer, size_t(n));
              handleHttp(c, bridge, webRoot);
            }
          }
        }
        if (c.tcp && c.output.size() < 8192)
          for (auto &line : bridge.poll(c.session, 16))
            c.output += line + "\n";
        if (c.output.size() > 2 * 1024 * 1024)
          dead = true;
        if (!c.output.empty() && FD_ISSET(c.fd, &writes)) {
          int n = send(c.fd, c.output.data(),
                       int(std::min(c.output.size(), size_t(32768))), 0);
          if (n > 0)
            c.output.erase(0, size_t(n));
          else if (n == 0 || WSAGetLastError() != WSAEWOULDBLOCK)
            dead = true;
        }
        if ((c.closing && c.output.empty()) ||
            micros() - c.last > uint64_t(c.tcp ? 15000000 : 5000000))
          dead = true;
        if (dead) {
          if (c.tcp)
            bridge.disconnect(c.session);
          closesocket(c.fd);
          c.fd = INVALID_SOCKET;
        }
      }
      clients.erase(std::remove_if(
                        clients.begin(), clients.end(),
                        [](const Client &c) { return c.fd == INVALID_SOCKET; }),
                    clients.end());
    }
    for (auto &c : clients) {
      if (c.tcp)
        bridge.disconnect(c.session);
      closesocket(c.fd);
    }
    closesocket(httpListen);
    closesocket(tcpListen);
    WSACleanup();
    return 0;
  } catch (const std::exception &e) {
    std::cerr << "CAN bridge: " << consoleMessage(e.what()) << "\n";
    return 1;
  }
}
