#!/usr/bin/env perl
# DocInABox Sugar: helper for docinabox/build/check-hosts.sh (see there). Copied from DocInABox Pulse
# (docinabox-pulse-android, docinabox/extract-hosts.pl); keep the two in step.
# Reads file paths on stdin and prints one "<host>\t<path>:<line>" line for, outside comments:
#   - the host of every http, https, ws, wss or ftp URL;
#   - the host of every protocol-relative URL in quotes ("//cdn.example.com/x");
#   - every bare host name in quotes or between XML/HTML tags, in any text file
#     ("api-mifit.huami.com", <string>evil.example.com</string>, "url": "evil.example.com");
#   - the same, after joining string literals concatenated with + in code
#     ("https://api." + "example.com"), and after replacing UPPER_CASE string constants defined
#     anywhere in the scanned code ("http://${CAMERA_HOST}/x", "http://" + CAMERA_HOST);
#   - for a URL host with a placeholder left in it ("https://${host}.evil.com", "https://%s.evil.com",
#     "https://" + region + ".evil.com"), the literal part before and after the placeholder;
#   - domain-suffix literals (".garmin.com") and bare hosts with spaces around them
#     (<string> evil.example.com </string>).
# Binary files are skipped. Gaps that remain are listed in SUGAR.md ("Host check").
use strict;
use warnings;

# A bare host is labels.tld where tld is a real top-level domain (docinabox/tlds.txt, the whole
# Public Suffix List, so "intervals.icu" or "x.shop" count). These look like host names but are not,
# so they are dropped:
#   - Java/Android package names and class names (reverse DNS: "com.example.app");
#   - file names ("logback.xml", "app.js");
#   - dotted identifiers with no letter-only TLD are never matched in the first place.
my $PKG = qr/^(?:com|org|net|io|de|ch|im|nl|fr|it|eu|me|gh|app|dev|nodomain|android|androidx|kotlin|kotlinx|java|javax|dalvik|okhttp3|ru|cn|uk|us|info|co|at|be|se|no|fi|pl|es|cz|hu|ro|br|in|jp|kr|lineageos|cyanogenmod|amazfitbip|edu)\./i;
my $FILE = qr/\.(?:xml|json|js|html?|css|txt|md|png|jpe?g|gif|svg|webp|bin|zip|gz|fw|res|gpx|fit|tcx|csv|db|so|jar|apk|kt|java|class|ksy|proto|pbw|wapp|rle|ota|hex|properties|pro|gradle|kts|log|ttf|otf|mp3|wav|ogg|opus|pdf|yml|yaml|sh|py|mk|ftl|aidl|dat|img|ini|cfg|conf|tmp|bak|lst|key|pem|crt|pbf|map|sqlite)$/i;

my $LABEL = qr/[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?/;
my $HOST  = qr/(?:$LABEL\.)+(?:[A-Za-z]{2,63}|xn--[A-Za-z0-9-]+)/;

my %TLD;
(my $dir = $0) =~ s{[^/]*$}{};
open(my $tf, '<', "${dir}tlds.txt") or die "cannot read ${dir}tlds.txt: $!";
while (<$tf>) { chomp; next if /^#/ || $_ eq ''; $TLD{lc $_} = 1; }
close $tf;

# Replace a comment with just its line breaks, so line numbers stay right.
sub keep_newlines { my $s = shift; (my $n = $s) =~ tr/\n//cd; return $n; }


# Placeholders a URL host can hold: Kotlin/Groovy templates, format strings, MessageFormat, and \0
# for a variable in a joined + chain.
my $PLACEHOLDER = qr/\$\{[^}]*\}|\$[A-Za-z_]\w*|%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z]|\{\d*\}|\x00/;

sub emit {
    my ($h, $where) = @_;
    $h = lc $h;
    $h =~ s/:\d*$//;        # :port
    $h =~ s/^[.-]+//;       # ".evil.com" after a placeholder
    $h =~ s/[.-]+$//;       # "https://appstore-api." + domain
    return unless $h =~ /^[a-z0-9]/ && $h =~ /^[a-z0-9.-]+$/;
    print "$h\t$where\n";
}

sub emit_url_host {
    my ($h, $where) = @_;
    $h =~ s/\\//g;          # regex-escaped dots: appstore-api\.repebble\.com
    $h =~ s/^[^@]*@//;      # user:password@
    my @parts = split /(?:$PLACEHOLDER)+/, $h, -1;
    if (@parts > 1) {       # the literal text before the first and after the last placeholder
        emit($parts[0], $where);
        emit($parts[-1], $where);
    } else {
        emit($h, $where);
    }
}

sub emit_bare_host {
    my ($h, $where) = @_;
    $h = lc $h;
    (my $tld = $h) =~ s/.*\.//;
    return unless $TLD{$tld};
    return if $h =~ $PKG || $h =~ $FILE;
    print "$h\t$where\n";
}

# All hosts in a piece of text. $lineof maps an offset in $s to "path:line".
sub scan {
    my ($s, $lineof) = @_;
    while ($s =~ m{\b(?:https?|wss?|ftp)://([^/\s"'<>()\[\]|,;`?#]+)}gi) { emit_url_host($1, $lineof->($-[1])); }
    while ($s =~ m{["'(=]//($HOST)(?=[/:"'\\)])}g)                       { emit_url_host($1, $lineof->($-[1])); }
    # Bare host: after a quote or ">" and optional spaces and dot, before an optional :port and /path,
    # optional spaces, then a quote or "<". Spaces may include line breaks (XML text, raw strings).
    while ($s =~ m{["'>][ \t\n]*\.?($HOST)(?::\d+)?(?:/[^"'<>\s]*)?[ \t\n]*(?=\\?["'<])}g) {
        emit_bare_host($1, $lineof->($-[1]));
        pos($s) = $+[1];    # the closing quote may open the next string
    }
}

# A function giving "path:line" for an offset in $text.
sub line_finder {
    my ($path, $text) = @_;
    my @nl = (0);
    push @nl, $+[0] while $text =~ /\n/g;
    return sub {
        my $pos = shift;
        my ($lo, $hi) = (0, $#nl);
        while ($lo < $hi) { my $mid = int(($lo + $hi + 1) / 2); if ($nl[$mid] <= $pos) { $lo = $mid } else { $hi = $mid - 1 } }
        return "$path:" . ($lo + 1);
    };
}

my $CODE = qr/\.(?:java|kt|kts|aidl|js|proto|c|cc|cpp|cxx|h|hh|hpp|hxx|inc|groovy|gradle|ftl)$/i;
my $LIT  = qr/"(?:[^"\\\n]|\\.)*"/;

# Pass 1: read and strip comments; collect UPPER_CASE string constants from code.
my (@files, %text, %const);
while (my $path = <STDIN>) {
    chomp $path;
    next if -d $path || -B $path;
    open(my $fh, '<:raw', $path) or die "cannot read $path: $!";
    my $text = do { local $/; <$fh> };
    close $fh;
    $text =~ s/\r//g;
    if ($path =~ $CODE) {
        # Match string literals first, so "*/*" or "https://" inside a string never starts a comment.
        $text =~ s{("""[\s\S]*?"""|"(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)*')|(/\*[\s\S]*?\*/|//[^\n]*)}
                  { defined $1 ? $1 : keep_newlines($2) }ge;
        while ($text =~ m{\b([A-Z][A-Z0-9_]*)\s*(?::\s*String\s*)?=\s*($LIT)(?=[ \t]*(?:[;\n\},)]|$))}g) {
            my ($name, $value) = ($1, substr($2, 1, -1));
            $const{$name} = exists $const{$name} && (!defined $const{$name} || $const{$name} ne $value) ? undef : $value;
        }
    } elsif ($path =~ /\.(?:xml|html?|svg)$/i) {
        # Comments only; <script> blocks in HTML stay in and are scanned like the rest.
        $text =~ s{<!--[\s\S]*?-->}{ keep_newlines($&) }ge;
    } elsif ($path =~ /\.(?:ksy|ya?ml|properties|pro|sh|py|toml)$/i) {
        $text =~ s{(^|\s)#[^\n]*}{$1}g;
    }
    push @files, $path;
    $text{$path} = $text;
}

# A constant's value, or \0 (a placeholder) when it is unknown or defined with different values.
sub value_of { my $n = shift; return defined $const{$n} ? $const{$n} : "\x00"; }

# Pass 2: scan.
for my $path (@files) {
    my $text = $text{$path};
    my $lineof = line_finder($path, $text);
    scan($text, $lineof);
    next unless $path =~ $CODE;

    # Templates naming a known constant, "http://${Session.CAMERA_HOST}/x": scan the line with it filled in.
    while ($text =~ m{$LIT}g) {
        my ($lit, $start) = ($&, $-[0]);
        next unless $lit =~ /\$\{?(?:[\w.]*\.)?[A-Z][A-Z0-9_]*\b/;
        (my $filled = $lit) =~ s{\$\{(?:[\w.]*\.)?([A-Z][A-Z0-9_]*)\}|\$([A-Z][A-Z0-9_]*)\b}
                                { exists $const{$+} ? value_of($+) : $& }ge;
        my $at = $lineof->($start);
        scan($filled, sub { $at }) if $filled ne $lit;
    }

    # String literals joined with + (to each other, to constants or to variables), possibly over
    # several lines, and adjacent C/C++ literals ("https://api." "example.com", also after the
    # preprocessor expanded a macro into one): scan the joined value. A constant is filled in;
    # anything else is a placeholder.
    my $ident = qr/[A-Za-z_][\w.]*(?:\(\))?/;
    while ($text =~ m{($LIT(?:\s*\+\s*(?:$LIT|$ident)|\s*$LIT)+)}g) {
        my ($chain, $start) = ($1, $-[1]);
        my $joined = '';
        while ($chain =~ m{($LIT)|($ident)}g) {
            if (defined $1) { $joined .= substr($1, 1, -1); }
            else { (my $n = $2) =~ s/.*\.//; $n =~ s/\(\)$//; $joined .= $n =~ /^[A-Z][A-Z0-9_]*$/ ? value_of($n) : "\x00"; }
        }
        my $at = $lineof->($start);
        scan("\"$joined\"", sub { $at });
    }
}
