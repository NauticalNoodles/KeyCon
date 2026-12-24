# Rebuilds app/src/main/assets/words.txt from a FrequencyWords list plus the existing words.txt.
# Usage:
#   Invoke-WebRequest https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/en/en_50k.txt -OutFile en_50k.txt
#   .\tools\merge_words.ps1 -Big en_50k.txt -Words app\src\main\assets\words.txt -Out words_new.txt
# -HandStart is the token index in the old list where the hand-picked words begin (after the web list).
param([string]$Big, [string]$Words, [string]$Out, [int]$HandStart = 9870)

# Rank words by the subtitle list; the old web list and hand-picked words keep a fair place.
$utf8 = New-Object Text.UTF8Encoding $false

$block = @(
  # strong profanity
  'fuck','fucking','fucked','fucker','fuckers','fucks','fuckin','motherfucker','motherfuckers','motherfucking',
  'shit','shits','shitty','shitting','bullshit','horseshit','shithead','dipshit','apeshit',
  'bitch','bitches','bitching','bitchy','bastard','bastards',
  'cunt','cunts','dick','dicks','dickhead','cock','cocks','cocksucker','pussy','pussies','twat','prick','pricks',
  'asshole','assholes','ass','asses','arse','arsehole','jackass','dumbass','smartass',
  'whore','whores','slut','sluts','slutty','skank','tits','titties','boobs','boob',
  'wanker','wankers','wank','bollocks','piss','pissed','pissing','jerkoff','blowjob','handjob','dildo',
  'cum','cumming','jizz','porn','porno','horny','masturbate','masturbating',
  # slurs
  'nigger','niggers','nigga','niggas','faggot','faggots','fag','fags','dyke','dykes','retard','retards','retarded',
  'spic','spics','chink','chinks','kike','kikes','gook','gooks','wetback','tranny','trannies','coon','coons',
  'beaner','beaners','paki','pakis','raghead','towelhead','honky','homo','homos',
  # halves of split contractions and apostrophe-less spellings: the real contractions are suggested instead
  'don','didn','doesn','isn','wasn','aren','weren','hasn','hadn','couldn','wouldn','shouldn','mustn','needn','ain',
  've','ll','re','em','im','ive','dont','youre','thats','whats','didnt','isnt','doesnt','couldnt','wouldnt',
  'shouldnt','wasnt','arent','werent','hasnt','havent','hadnt','theyre','weve','youve','youll','theyve','itll'
)
$blocked = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
foreach ($b in $block) { [void]$blocked.Add($b) }

# Raw subtitle ranks, including fragments like 'm and don, used to place contractions.
$raw = New-Object 'System.Collections.Generic.Dictionary[string,int]' ([StringComparer]::Ordinal)
$rank = New-Object 'System.Collections.Generic.Dictionary[string,double]' ([StringComparer]::Ordinal)
$i = 0; $kept = 0
foreach ($line in [IO.File]::ReadLines($Big, $utf8)) {
  $w = ($line -split ' ')[0]
  if (-not $raw.ContainsKey($w)) { $raw[$w] = $i }
  $i++
  if ($w -cnotmatch '^[a-z]+$') { continue }
  if ($w.Length -lt 2 -and $w -ne 'a' -and $w -ne 'i') { continue }
  if ($blocked.Contains($w)) { continue }
  if (-not $rank.ContainsKey($w)) { $rank[$w] = $raw[$w]; $kept++ }
}

$old = New-Object System.Collections.Generic.List[string]
foreach ($line in [IO.File]::ReadLines($Words, $utf8)) {
  if ($line.StartsWith('#')) { continue }
  foreach ($t in ($line.Trim() -split '\s+')) { if ($t) { $old.Add($t) } }
}
$scale = $i / [double]$HandStart
$display = New-Object 'System.Collections.Generic.Dictionary[string,string]' ([StringComparer]::Ordinal)
for ($j = 0; $j -lt $old.Count; $j++) {
  $t = $old[$j]
  $low = $t.ToLowerInvariant()
  if ($t -cne $low) { $display[$low] = $t }
  if ($blocked.Contains($low)) { continue }
  if ($low -match "^([a-z]+)'([a-z]+)$") {
    # it's -> later of "it" and "'s" in the subtitles; don't -> later of "don" and "'t".
    $a = $Matches[1]; $b = "'" + $Matches[2]
    $r = if ($raw.ContainsKey($a) -and $raw.ContainsKey($b)) { [Math]::Max($raw[$a], $raw[$b]) } else { 20000 }
  } elseif ($j -ge $HandStart) {
    $r = 12000 + ($j - $HandStart)   # hand-picked words (gaming etc.)
  } else {
    $r = $j * $scale                 # web list, stretched to the same range
  }
  if (-not $rank.ContainsKey($low) -or $r -lt $rank[$low]) { $rank[$low] = $r }
}

$sorted = $rank.GetEnumerator() | Sort-Object Value, Key | ForEach-Object { $_.Key }
$lines = New-Object System.Collections.Generic.List[string]
$lines.Add('# PadKeys dictionary, most common first. Sources: google-10000-english (no swears); FrequencyWords en_50k (OpenSubtitles 2018, by hermitdave, CC BY-SA 4.0); hand-picked additions.')
foreach ($w in $sorted) {
  $lines.Add($w)
  if ($display.ContainsKey($w)) { $lines.Add($display[$w]) }   # capitalised spelling right after: sets how it's shown
}
[IO.File]::WriteAllLines($Out, $lines, $utf8)
"subtitle words kept: $kept; old tokens: $($old.Count); total unique: $($rank.Keys.Count)"
