// A music player without sound that tells Windows about its songs, the way Spotify does. Only for the test.
using System;
using System.IO;
using System.Threading.Tasks;
using Windows.Media;
using Windows.Media.Playback;
using Windows.Storage;
using Windows.Storage.Streams;

string[] titles = { "Zürich \u2013 日本", "Second song" };
int song = 0;
bool playing = true;
var player = new MediaPlayer();
player.CommandManager.IsEnabled = false;
var controls = player.SystemMediaTransportControls;
controls.IsEnabled = controls.IsPlayEnabled = controls.IsPauseEnabled = controls.IsNextEnabled = true;
controls.IsPreviousEnabled = false;
var cover = RandomAccessStreamReference.CreateFromFile(await StorageFile.GetFileFromPathAsync(Path.GetFullPath(args[0])));

void Tell() {
    var shown = controls.DisplayUpdater;
    shown.Type = MediaPlaybackType.Music;
    shown.MusicProperties.Title = titles[song];
    shown.MusicProperties.Artist = "Arete";
    shown.MusicProperties.AlbumTitle = "Test";
    shown.Thumbnail = song == 0 ? cover : null;
    shown.Update();
    controls.PlaybackStatus = playing ? MediaPlaybackStatus.Playing : MediaPlaybackStatus.Paused;
    controls.UpdateTimelineProperties(new SystemMediaTransportControlsTimelineProperties {
        StartTime = TimeSpan.Zero, EndTime = TimeSpan.FromSeconds(200), Position = TimeSpan.FromSeconds(50),
        MinSeekTime = TimeSpan.Zero, MaxSeekTime = TimeSpan.FromSeconds(200),
    });
}

controls.ButtonPressed += (_, pressed) => {
    Console.WriteLine("pressed " + pressed.Button);
    switch (pressed.Button) {
        case SystemMediaTransportControlsButton.Pause: playing = false; break;
        case SystemMediaTransportControlsButton.Play: playing = true; break;
        case SystemMediaTransportControlsButton.Next: song = 1; break;
    }
    Tell();
};
Tell();
Console.WriteLine("ready");
await Task.Delay(TimeSpan.FromSeconds(90));
