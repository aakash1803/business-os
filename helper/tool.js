import { execFile, spawn } from 'node:child_process';

const windows = process.platform === 'win32';

// A tool started from inside another Claude Code session must not think it is part of it.
const env = Object.fromEntries(
  Object.entries(process.env).filter(([key]) => !/^CLAUDE(CODE|_CODE|_PID|_EFFORT)/.test(key)),
);

// npm installs some tools on Windows as .cmd files, which only cmd.exe can start. Every argument
// passed here is a fixed word or a checked id; what the user types goes through standard input.
const command = (name, args, viaShell) =>
  viaShell ? ['cmd.exe', ['/d', '/s', '/c', name, ...args]] : [name, args];

export function start(name, args, cwd, viaShell = false, extra = {}) {
  const [file, all] = command(name, args, viaShell && windows);
  return spawn(file, all, { cwd, env: { ...env, ...extra }, windowsHide: true });
}

export function stop(child) {
  if (windows) execFile('taskkill', ['/pid', String(child.pid), '/t', '/f'], () => {});
  else child.kill();
}

export function output(name, args, viaShell = false) {
  const [file, all] = command(name, args, viaShell && windows);
  return new Promise((resolve) => {
    execFile(file, all, { env, timeout: 20_000, windowsHide: true }, (error, stdout) =>
      resolve({ ok: !error, stdout: String(stdout) }),
    );
  });
}
