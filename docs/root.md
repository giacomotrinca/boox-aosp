# Root for apps

On this build `adb root` already gives a root shell to the computer. For apps on the tablet there is `device/onyx/maxlumi2/su`:

- `su` is what apps run. It has no privileges: it passes its input, output and arguments to the service.
- `booxsud` is the service. It learns who is calling from the kernel, not from the caller, and runs the command only if that app was allowed.
- The first time, the home app shows a question with *Deny* and *Allow*. Without an answer in 30 seconds the request is refused, and the app may ask again.

The answer is remembered by package and uid together, so it does not pass to another app after an uninstall. To change it, hold the name of the app in the list of apps.

An app with root can read and change everything on the tablet, including the data of other apps. Magisk and its modules are not supported: they need a modified `boot` partition, which this project does not touch. `user` builds do not include any of this.
