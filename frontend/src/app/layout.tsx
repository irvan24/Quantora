import type { Metadata } from "next";
import { Mulish, Newsreader } from "next/font/google";
import { AuthProvider } from "@/components/auth/auth-provider";
import { themeBootstrap } from "@/lib/theme";
import "./globals.css";

const mulish = Mulish({
  subsets: ["latin"],
  variable: "--font-mulish",
  weight: ["300", "400", "500", "600", "700"],
});

const newsreader = Newsreader({
  subsets: ["latin"],
  variable: "--font-newsreader",
  style: ["italic"],
  weight: ["300"],
});

export const metadata: Metadata = {
  title: "Quantora",
  description: "Better thinking. Better investing.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="en"
      suppressHydrationWarning
      className={`${mulish.variable} ${newsreader.variable} h-full antialiased`}
    >
      <head><script dangerouslySetInnerHTML={{ __html: themeBootstrap }} /></head>
      <body className="min-h-full bg-background font-sans text-foreground">
        <AuthProvider>{children}</AuthProvider>
      </body>
    </html>
  );
}
