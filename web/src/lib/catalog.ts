import { PLEZY } from "./sites";
export const VIEWTUBE = "io.github.aleixrodriala.arc";
export const streaming = [
  { id:"com.hulu.plus", name:"Hulu", mark:"hulu", color:"#1ce783", url:"https://www.hulu.com/activate", help:"Use a MyDisney account. TV activation requires a code displayed by Hulu." },
  { id:"com.disney.disneyplus", name:"Disney+", mark:"D+", color:"#54e2e5", url:"https://www.disneyplus.com/begin", help:"Use MyDisney on the tablet. Only enter an eight-digit code if Disney+ displays one." },
  { id:"com.wbd.stream", name:"HBO Max", mark:"HBO", color:"#d9cfff", url:"https://www.hbomax.com/signin", help:"Requires a supported device and store installation. Use the TV link only if the app offers it." },
  { id:"com.amazon.avod.thirdpartyclient", name:"Prime Video", mark:"prime", color:"#65bdff", url:"https://www.amazon.com/mytv", help:"Sign in with Amazon. On supported players approve the notification or scan the QR code." },
];
export const catalog = [
  {id:PLEZY, name:"Plex", pin:"site:plex", help:"Open Plezy → Show QR Code and approve on Plex’s site. Plex Web has a separate sign-in."},
  {id:VIEWTUBE, name:"ViewTube", help:"Unofficial YouTube client. Browse signed out or use You → Sign in. Check Google’s consent screen before granting access."},
  {id:"site:youtube", name:"YouTube Web", help:"Open YouTube and choose Sign in. Google may require a supported browser."},
  {id:"com.netflix.mediaclient", name:"Netflix", help:"Sign in on the tablet with an email or text code from Netflix, or your password."},
  ...streaming,
  {id:"site:spotify", name:"Spotify Web", help:"Sign in on the website. For the Now Playing widget, use Connected Accounts on your phone."},
  {id:"site:audible", name:"Audible", help:"Sign in with Amazon. Tap Keyboard for a supported email or password field."},
];
