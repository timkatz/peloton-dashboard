import { expect, test } from "bun:test";
import { allowedRedirect } from "./spotifyLimits";

test("Spotify redirects require HTTPS or a loopback IP with a port", () => {
  for (const address of ["https://demo.example/", "http://127.0.0.1:8787/", "http://[::1]:8000/"])
    expect(allowedRedirect(new URL(address))).toBe(true);
  for (const address of ["https://localhost/", "http://localhost:8787/", "http://127.0.0.1/", "http://demo.example/", "https://*.example/"])
    expect(allowedRedirect(new URL(address))).toBe(false);
});
