from pdfminer.high_level import extract_text
for f in [r"D:/A_Project/原始数据处理-资料/原始记录模板/余肖锋/ICP/W26001-W26006 Si.pdf",
          r"D:/A_Project/原始数据处理-资料/原始记录模板/余肖锋/ICP/W26001-W26006 Sr.pdf"]:
    print("\n\n########## FILE:", f)
    try:
        txt = extract_text(f)
        print(repr(txt[:3000]))
    except Exception as e:
        print("ERR", e)
