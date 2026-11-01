@echo off
rem Builds dist\SpendingTrackerPC.exe (needs Python with PyInstaller, e.g. Anaconda)
cd /d "%~dp0"
python -m PyInstaller --noconfirm --onefile --windowed --name SpendingTrackerPC --icon "%~dp0app.ico" ^
  --add-data "%~dp0app.ico;." --distpath dist --workpath build --specpath build spending_tracker_pc.py
