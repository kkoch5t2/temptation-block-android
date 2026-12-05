#!/usr/bin/env python3
"""Language resources: Japanese/English parity, placeholders, and translated duration text."""
import re,subprocess,sys,tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

root=Path(__file__).resolve().parents[1]
res=root/"app/src/main/res"
java=root/"app/src/main/java/jp/personal/entertainmentguard"

def android_text(raw):
    """Value as Android shows it: surrounding quotes keep edge whitespace; backslash escapes resolve."""
    text=raw
    if len(text)>=2 and text.startswith('"') and text.endswith('"'):text=text[1:-1]
    return re.sub(r"\\(.)",lambda m:"\n" if m.group(1)=="n" else m.group(1),text)

def load(path):
    tree=ET.parse(path).getroot()
    strings={e.get("name"):android_text("".join(e.itertext())) for e in tree.findall("string")}
    plurals={e.get("name"):{i.get("quantity"):android_text(i.text) for i in e.findall("item")} for e in tree.findall("plurals")}
    return strings,plurals

def placeholders(text):
    return sorted(re.findall(r"%(?:\d+\$)?[sd]",text or ""))

def fail(message):
    print("FAIL:",message);sys.exit(1)

en,en_plurals=load(res/"values/strings.xml")
ja,ja_plurals=load(res/"values-ja/strings.xml")
# app_name is identical in both files (the display name does not change).
for name in sorted((set(en)^set(ja))-{"app_name"}):
    fail("string only in one language: "+name)
if set(en_plurals)!=set(ja_plurals):fail("plurals differ between languages")
for name in en:
    if name=="app_name":continue
    a,b=placeholders(en[name]),placeholders(ja[name])
    if len(a)!=len(b):fail("placeholder count differs: "+name)
    if "%" in en[name].replace("%%","") and not a:fail("bare percent sign in "+name)
for name in en_plurals:
    if "other" not in en_plurals[name] or "other" not in ja_plurals[name]:fail("plural without other: "+name)
if en["app_name"]!="誘惑ブロック":fail("display name must stay unchanged")
for name,text in en.items():
    if name in ("app_name","language_card_title","language_title","language_button","compat_009","main_011","main_024"):continue
    if re.search(r"[ぁ-んァ-ヶ一-龠]",text):fail("English text contains Japanese: "+name)
for name,text in ja.items():
    if name in ("locale_tag",) or name.startswith("language"):continue
if en["locale_tag"]!="en" or ja["locale_tag"]!="ja":fail("locale_tag")

# Every string used in code exists; strings read by key through Msg exist as well.
code="".join(p.read_text(encoding="utf-8") for p in java.glob("*.java"))
for name in set(re.findall(r"R\.string\.([a-z_0-9]+)",code))|set(re.findall(r'Msg\.[tf]\("([a-z_]+)"',code)):
    if name not in en:fail("missing string: "+name)
for name in set(re.findall(r"R\.plurals\.([a-z_0-9]+)",code)):
    if name not in en_plurals:fail("missing plural: "+name)

# Pure-Java duration and cooldown text follows the installed source and keeps Japanese by default.
with tempfile.TemporaryDirectory(prefix="guard-l10n-") as folder:
    tmp=Path(folder)
    (tmp/"jp/personal/entertainmentguard").mkdir(parents=True)
    test=tmp/"jp/personal/entertainmentguard/LocalizationTest.java"
    values={k:v for k,v in en.items()}
    entries=",".join('"%s","%s"'%(k,v.replace("\\","\\\\").replace('"','\\"').replace("\n","\\n")) for k,v in values.items() if k.startswith(("duration_","cooldown_")))
    test.write_text("""
package jp.personal.entertainmentguard;
import java.util.*;
public class LocalizationTest {
  static void eq(String a,String b){if(!a.equals(b)){System.err.println("FAIL: "+a+" != "+b);System.exit(1);}}
  public static void main(String[] args){
    eq(DurationFormat.remaining(93_784_000L),"1日 2時間3分4秒");
    eq(DurationFormat.remaining(3_661_000L),"1時間1分1秒");
    eq(UsageLimit.formatRemaining(600_000L,0),"0時間10分0秒");
    eq(CooldownPolicy.label(0),"なし");
    eq(CooldownPolicy.label(30),"30秒");
    String[] kv=new String[]{%s};
    Map<String,String> table=new HashMap<>();
    for(int i=0;i<kv.length;i+=2)table.put(kv[i],kv[i+1]);
    Msg.install(table::get);
    eq(DurationFormat.remaining(93_784_000L),"1d 2h 3m 4s");
    eq(DurationFormat.remaining(3_661_000L),"1h 1m 1s");
    eq(UsageLimit.formatRemaining(600_000L,0),"0h 10m 0s");
    eq(CooldownPolicy.label(0),"None");
    eq(CooldownPolicy.label(30),"30 s");
  }
}
"""%entries,encoding="utf-8")
    files=[java/"Msg.java",java/"DurationFormat.java",java/"UsageLimit.java",java/"CooldownPolicy.java",test]
    subprocess.run(["javac","-d",str(tmp),*map(str,files)],check=True)
    subprocess.run(["java","-cp",str(tmp),"jp.personal.entertainmentguard.LocalizationTest"],check=True)
print("PASS localization resources")
